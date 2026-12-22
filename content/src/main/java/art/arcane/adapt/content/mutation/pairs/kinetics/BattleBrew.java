package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.event.AdaptStoppingEvent;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.PotionRecord;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kinetics leading Brewing, third ability: each mace or spear kill drives one potion effect you drank, splashed or stood
 * in up a level for a while. The raised level is an overlay on the brewed one: when it lapses the brewed level and its
 * remaining time come back, and the brewed level is put back at once when you leave.
 */
public final class BattleBrew extends PairAbility<BattleBrew.Config> {
  static final Id CUE = Id.adapt("kinetics/battle_brew");
  private static final Id STRENGTH = Id.minecraft("strength");
  private static final Id CLINK = Id.minecraft("block.glass.hit");
  private static final Id BUBBLE = Id.minecraft("block.brewing_stand.brew");
  private static final int SETTLE_SLACK_TICKS = 20;
  /** Set while this ability removes and re-adds an effect itself, so those events are not read as a cleanse. */
  private static final ThreadLocal<Boolean> RESTORING = new ThreadLocal<>();
  private final Map<UUID, Map<Id, Brewed>> brewed = playerState();

  public BattleBrew(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glowstone_dust"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().bonusCapByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().overlayTicks * 50L, 0), 2);
    int refresh = byLevel(getConfig().refreshSecondsByLevel, level);
    statLore(v, refresh <= 0 ? "none" : Format.duration(refresh * 1000L, 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    if (e.entity() instanceof PlayerRef dead) {
      brewed.remove(dead.uuid());
    }
    PlayerRef p = e.killer();
    if (p == null || p.uuid().equals(e.entity().uuid()) || !(e.directDamager() instanceof PlayerRef direct)
        || !direct.uuid().equals(p.uuid()) || !KineticsKit.holdsMaceOrSpear(p) || getActiveLevel(p) <= 0) {
      return;
    }
    fire(p, e.entity(), e.entity().location(), false);
  }

  /** A cleanse or a cleared effect ends the record; the ability's own swaps do not. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    if (RESTORING.get() != null || e.isCancelled() || (e.action() != EntityPotionEffectEvent.Action.REMOVED
        && e.action() != EntityPotionEffectEvent.Action.CLEARED)) {
      return;
    }
    Map<Id, Brewed> mine = brewed.get(e.entity().uuid());
    if (mine != null) {
      mine.remove(e.modifiedType());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    release(e.player());
  }

  @Handle
  public void on(AdaptStoppingEvent e) {
    for (UUID id : new ArrayList<>(brewed.keySet())) {
      PlayerRef p = AdaptApi.platform().host().player(id);
      if (p != null) {
        release(p);
      }
    }
    brewed.clear();
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    int level = use.level();
    long now = AdaptApi.clock().tick();
    Map<Id, Brewed> mine = brewed.computeIfAbsent(p.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
    List<Candidate> candidates = candidates(p, mine, now);
    int cap = byLevel(getConfig().bonusCapByLevel, level);
    Candidate pick = candidates.stream().filter((Candidate c) -> c.brewed().bonus < cap)
        .min(Comparator.comparingInt((Candidate c) -> c.brewed().bonus)
            .thenComparing((Candidate c) -> STRENGTH.equals(c.type()) ? 0 : 1)
            .thenComparing((Candidate c) -> c.type().toString()))
        .orElse(null);
    Rgb tint;
    int amplifier;
    if (pick != null) {
      pick.brewed().bonus++;
      arm(p, pick, level, now);
      tint = BrewFx.color(pick.type());
      amplifier = pick.brewed().base + pick.brewed().bonus;
    } else {
      Candidate raised = null;
      for (Candidate c : candidates) {
        if (c.brewed().bonus > 0) {
          arm(p, c, level, now);
          raised = c;
        }
      }
      if (raised == null) {
        return Outcome.MISSED;
      }
      tint = BrewFx.color(raised.type());
      amplifier = raised.brewed().base + raised.brewed().bonus;
    }
    cue(p, tint, amplifier);
    addStat(p, "kinetics.battle-brew.raises", 1);
    return Outcome.QUIET;
  }

  /** The player's running effects that came from a drink, splash or cloud and may be raised, in no order. */
  private List<Candidate> candidates(PlayerRef p, Map<Id, Brewed> mine, long now) {
    Set<Id> excluded = excluded();
    List<Candidate> found = new ArrayList<>();
    for (EffectInstance effect : p.effects()) {
      Id type = effect.type();
      if (excluded.contains(type) || !Brews.beneficial(type) || Brews.instant(type) || effect.ambient()
          || effect.isInfinite() || effect.durationTicks() <= 0) {
        continue;
      }
      Brewed entry = mine.get(type);
      if (entry != null && effect.amplifier() != entry.base + entry.bonus) {
        mine.remove(type);
        entry = null;
      }
      if (entry == null) {
        PotionRecord.Entry given = PotionRecord.given(p, type);
        if (given == null || given.amplifier() != effect.amplifier()) {
          continue;
        }
        entry = new Brewed(effect.amplifier(), now + effect.durationTicks(), effect.particles(), effect.icon());
        mine.put(type, entry);
      }
      found.add(new Candidate(type, entry));
    }
    return found;
  }

  private Set<Id> excluded() {
    Set<Id> ids = new HashSet<>();
    for (String id : getConfig().excludedEffects) {
      ids.add(Id.parse(id));
    }
    return ids;
  }

  /** Puts the raised level on the player for the overlay time, never past the brewed effect's own end, and schedules its end. */
  private void arm(PlayerRef p, Candidate candidate, int level, long now) {
    Config c = getConfig();
    Brewed b = candidate.brewed();
    int refresh = byLevel(c.refreshSecondsByLevel, level);
    if (refresh > 0) {
      b.baseEnd = Math.max(b.baseEnd, now + refresh * 20L);
    }
    int ticks = (int) Math.max(1L, Math.min(c.overlayTicks, b.baseEnd - now));
    p.addEffect(EffectInstance.of(candidate.type(), ticks, b.base + b.bonus).withParticles(b.particles).withIcon(b.icon));
    int generation = ++b.generation;
    Map<Id, Brewed> mine = brewed.get(p.uuid());
    AdaptApi.scheduler().runEntity(p, () -> settle(p, candidate.type(), b, generation, mine), ticks + 1L, () -> { });
  }

  /** The overlay lapsed: the brewed level and what is left of its time come back. */
  private void settle(PlayerRef p, Id type, Brewed b, int generation, Map<Id, Brewed> mine) {
    if (b.generation != generation || mine == null || mine.get(type) != b) {
      return;
    }
    b.bonus = 0;
    restore(p, type, b, mine);
  }

  private void restore(PlayerRef p, Id type, Brewed b, Map<Id, Brewed> mine) {
    long remaining = b.baseEnd - AdaptApi.clock().tick();
    EffectInstance current = p.effect(type);
    if (remaining <= 0L) {
      if (current != null && current.amplifier() > b.base) {
        swap(p, type, null);
      }
      mine.remove(type);
      return;
    }
    if (current == null || current.amplifier() != b.base || current.durationTicks() + SETTLE_SLACK_TICKS < remaining) {
      swap(p, type, EffectInstance.of(type, (int) remaining, b.base).withParticles(b.particles).withIcon(b.icon));
    }
  }

  private static void swap(PlayerRef p, Id type, EffectInstance replacement) {
    RESTORING.set(Boolean.TRUE);
    try {
      p.removeEffect(type);
      if (replacement != null) {
        p.addEffect(replacement);
      }
    } finally {
      RESTORING.remove();
    }
  }

  /** Puts every raised effect of {@code p} back to its brewed level and forgets the player. */
  private void release(PlayerRef p) {
    Map<Id, Brewed> mine = brewed.remove(p.uuid());
    if (mine == null) {
      return;
    }
    for (Map.Entry<Id, Brewed> entry : mine.entrySet()) {
      Brewed b = entry.getValue();
      if (b.bonus > 0) {
        b.bonus = 0;
        b.generation++;
        restore(p, entry.getKey(), b, mine);
      }
    }
  }

  private void cue(PlayerRef p, Rgb tint, int amplifier) {
    Loc at = p.location();
    cue(at, new FxCue(CUE, KineticsKit.args(this).color("tint", tint).integer("amplifier", amplifier + 1).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx.particle(BrewFx.swirl(tint), 10, 0D, 0.9D, 0D, 0.35D, 0.1D)
            .sound(CLINK, 0.6F, 1.5F).sound(BUBBLE, 0.4F, 0.6F));
  }

  private record Candidate(Id type, Brewed brewed) {
  }

  /** What a brewed effect was when first raised, and how far it has been raised since. */
  private static final class Brewed {
    private final int base;
    private final boolean particles;
    private final boolean icon;
    private long baseEnd;
    private int bonus;
    private int generation;

    Brewed(int base, long baseEnd, boolean particles, boolean icon) {
      this.base = base;
      this.baseEnd = baseEnd;
      this.particles = particles;
      this.icon = icon;
    }
  }

  @ConfigDescription("Each mace or spear kill drives one potion effect you drank, splashed or stood in up a level for a short while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most levels above the brewed one an effect can be driven to at levels 1, 2 and 3.", impact = "Higher values let a long fight reach stronger effects.")
    int[] bonusCapByLevel = {1, 1, 2};
    @ConfigDoc(value = "How long a driven level lasts after the kill that set or refreshed it, in ticks.", impact = "Higher values keep the raised level up longer between kills.")
    int overlayTicks = 200;
    @ConfigDoc(value = "Seconds a kill tops the brewed effect's remaining time up to at levels 1, 2 and 3; 0 leaves it alone.", impact = "Higher values keep a brew running longer through a fight.")
    int[] refreshSecondsByLevel = {0, 60, 60};
    @ConfigDoc(value = "Effects that are never raised: ones with no levels to gain and ones that already carry the fight.", impact = "Removing an entry lets that effect be raised.")
    String[] excludedEffects = {"minecraft:resistance", "minecraft:absorption", "minecraft:health_boost", "minecraft:regeneration",
        "minecraft:instant_health", "minecraft:instant_damage", "minecraft:fire_resistance", "minecraft:water_breathing",
        "minecraft:night_vision", "minecraft:invisibility", "minecraft:slow_falling", "minecraft:saturation"};
  }
}

package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Brewing, second ability: each counted shovel swing of natural soft ground stretches every
 * beneficial potion effect on you, up to a fixed multiple of its brewed length per application, and while you have
 * dug in the last few seconds each of those effects is one level higher, capped per effect. The step is an overlay:
 * the base level comes back when the dig window lapses, on logout, and nothing is ever written to an item.
 */
public final class SteepedSpoil extends PairAbility<SteepedSpoil.Config> {
  private static final Set<EntityPotionEffectEvent.Cause> POTION = EnumSet.of(EntityPotionEffectEvent.Cause.POTION_DRINK,
      EntityPotionEffectEvent.Cause.POTION_SPLASH, EntityPotionEffectEvent.Cause.AREA_EFFECT_CLOUD);
  private static final Set<EntityPotionEffectEvent.Cause> ALIEN = EnumSet.of(EntityPotionEffectEvent.Cause.BEACON,
      EntityPotionEffectEvent.Cause.CONDUIT, EntityPotionEffectEvent.Cause.COMMAND);
  private final Map<UUID, Map<Id, Applied>> applied = new ConcurrentHashMap<>();
  private final Map<UUID, Long> lastDig = new ConcurrentHashMap<>();
  private final Set<UUID> writing = ConcurrentHashMap.newKeySet();

  /** One potion application: its brewed length, when it landed, and the level it was brewed at. */
  private static final class Applied {
    private final int brewedTicks;
    private final long appliedAt;
    private final int baseAmplifier;
    private boolean stepped;

    private Applied(int brewedTicks, long appliedAt, int baseAmplifier) {
      this.brewedTicks = brewedTicks;
      this.appliedAt = appliedAt;
      this.baseAmplifier = baseAmplifier;
    }
  }

  private record Swing(Loc at) {
  }

  public SteepedSpoil(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honey_bottle"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    for (UUID id : applied.keySet()) {
      PlayerRef player = AdaptApi.platform().host().player(id);
      if (player != null) {
        restore(player);
      }
    }
    applied.clear();
    lastDig.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().secondsPerSwingByLevel, level) * 1000L, 0), 1);
    statLore(v, "x" + byLevel(getConfig().capMultiplierByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || writing.contains(player.uuid())) {
      return;
    }
    Id type = e.modifiedType();
    EffectInstance effect = e.newEffect();
    boolean landed = e.action() == EntityPotionEffectEvent.Action.ADDED
        || e.action() == EntityPotionEffectEvent.Action.CHANGED;
    if (landed && effect != null && POTION.contains(e.cause()) && Brews.beneficial(type) && !effect.isInfinite()
        && getActiveLevel(player) > 0) {
      applied.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>())
          .put(type, new Applied(effect.durationTicks(), AdaptApi.clock().tick(), effect.amplifier()));
      return;
    }
    boolean adaptAdded = e.action() == EntityPotionEffectEvent.Action.ADDED
        && e.cause() == EntityPotionEffectEvent.Cause.PLUGIN;
    if (!landed || ALIEN.contains(e.cause()) || adaptAdded) {
      forget(player.uuid(), type);
    }
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    Map<Id, Applied> mine = applied.get(player.uuid());
    if (e.isCancelled() || mine == null || mine.isEmpty() || getActiveLevel(player) <= 0 || !Digging.naturalSwing(e)) {
      return;
    }
    fire(player, null, e.block().center(), false, new Swing(e.block().center()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    restore(e.player());
    applied.remove(e.player().uuid());
    lastDig.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    applied.remove(e.player().uuid());
    lastDig.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Swing swing = context(Swing.class);
    PlayerRef player = use.player();
    Map<Id, Applied> mine = applied.get(player.uuid());
    if (swing == null || mine == null) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().tick();
    int add = byLevel(getConfig().secondsPerSwingByLevel, use.level()) * 20;
    int cap = byLevel(getConfig().capMultiplierByLevel, use.level());
    Id shown = null;
    boolean onset = false;
    for (Map.Entry<Id, Applied> entry : Map.copyOf(mine).entrySet()) {
      Id type = entry.getKey();
      Applied record = entry.getValue();
      EffectInstance active = player.effect(type);
      if (active == null || active.isInfinite()) {
        mine.remove(type);
        continue;
      }
      long room = ((long) cap * record.brewedTicks) - (now - record.appliedAt);
      int remaining = (int) Math.max(active.durationTicks(), Math.min(active.durationTicks() + (long) add, room));
      int amplifier = Math.max(record.baseAmplifier, Math.min(record.baseAmplifier + 1, stepCap(type)));
      if (remaining > active.durationTicks()) {
        shown = type;
      }
      if (remaining != active.durationTicks() || amplifier != active.amplifier()) {
        onset |= !record.stepped && amplifier != record.baseAmplifier;
        write(player, active, remaining, amplifier);
      }
      record.stepped = amplifier != record.baseAmplifier;
    }
    lastDig.put(player.uuid(), now);
    long window = Math.max(1L, getConfig().digWindowMillis / 50L);
    AdaptApi.scheduler().runEntity(player, () -> lapse(player), window + 1L);
    if (shown == null && !onset) {
      return Outcome.MISSED;
    }
    cue(player, swing.at(), shown == null ? SkillMaterial.BREWING_GLASS : BrewFx.color(shown), onset);
    return Outcome.QUIET;
  }

  /** Drops the amplifier step once the player has not dug for the window. */
  private void lapse(PlayerRef player) {
    Long dug = lastDig.get(player.uuid());
    long window = Math.max(1L, getConfig().digWindowMillis / 50L);
    if (dug != null && AdaptApi.clock().tick() - dug >= window) {
      restore(player);
    }
  }

  private void restore(PlayerRef player) {
    Map<Id, Applied> mine = applied.get(player.uuid());
    if (mine == null) {
      return;
    }
    for (Map.Entry<Id, Applied> entry : mine.entrySet()) {
      Applied record = entry.getValue();
      if (!record.stepped) {
        continue;
      }
      record.stepped = false;
      EffectInstance active = player.effect(entry.getKey());
      if (active != null && active.amplifier() != record.baseAmplifier) {
        write(player, active, active.durationTicks(), record.baseAmplifier);
      }
    }
  }

  private void write(PlayerRef player, EffectInstance active, int ticks, int amplifier) {
    writing.add(player.uuid());
    try {
      player.removeEffect(active.type());
      player.addEffect(EffectInstance.of(active.type(), ticks, amplifier).withAmbient(active.ambient())
          .withParticles(active.particles()).withIcon(active.icon()));
    } finally {
      writing.remove(player.uuid());
    }
  }

  private void forget(UUID player, Id type) {
    Map<Id, Applied> mine = applied.get(player);
    if (mine != null) {
      mine.remove(type);
    }
  }

  /** The highest amplifier the step may reach for {@code type}: Haste III is amplifier 2. */
  int stepCap(Id type) {
    Integer cap = getConfig().stepCaps.get(type.path());
    return cap == null ? getConfig().defaultStepCap : cap;
  }

  private void cue(PlayerRef player, Loc at, Rgb colour, boolean onset) {
    ExcavationFidelity.cue(this, at, "steeped_spoil", FxArgs.builder().color("tint", colour).flag("onset", onset).build(),
        FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
          fx.particle(BrewFx.swirl(colour), 2, 0, 0.3D, 0, 0.2D, 0.02D);
          if (onset) {
            fx.sound(Sounds.BLOCK_BREWING_STAND_BREW, 0.35F, 1.4F);
          }
        });
  }

  @ConfigDescription("Each swing that digs natural ground stretches your potion effects, and while you keep digging they are one level stronger.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Seconds each counted swing adds to every beneficial potion effect at levels 1, 2 and 3.", impact = "Higher values stretch potions faster.")
    int[] secondsPerSwingByLevel = {2, 3, 4};
    @ConfigDoc(value = "Longest total an application may last, as a multiple of its brewed duration, at levels 1, 2 and 3.", impact = "Higher values let one drink last longer.")
    int[] capMultiplierByLevel = {2, 3, 4};
    @ConfigDoc(value = "Milliseconds after the last counted swing the effects stay one level higher.", impact = "Higher values carry the step further from the dig.")
    long digWindowMillis = 3000L;
    @ConfigDoc(value = "Highest amplifier the step reaches per effect, by effect name; Haste III is 2.", impact = "Higher values let the step climb further.")
    Map<String, Integer> stepCaps = new LinkedHashMap<>(Map.of("haste", 2, "strength", 2, "speed", 2, "jump_boost", 2,
        "regeneration", 1, "resistance", 1));
    @ConfigDoc(value = "Highest amplifier the step reaches for an effect not in the list; level II is 1.", impact = "Higher values let other effects climb further.")
    int defaultStepCap = 1;
  }
}

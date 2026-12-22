package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.StealthUnseen;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Brewing, third ability: a mob carrying Blindness, Darkness or Nausea from your own splash, cloud,
 * Coated Ambush burst or bandolier dose cannot see you while the window lasts. It drops you, every hit on it counts
 * as unseen whichever way it faces, and hitting it does not give you away. Your Decay and Fatigue on it lengthen the
 * window. When the window ends the mob is out of reach of a new one for a while.
 */
public final class Cataract extends PairAbility<Cataract.Config> {
  private static final Set<Id> BLINDERS = Set.of(Id.minecraft("blindness"), Id.minecraft("darkness"), Id.minecraft("nausea"));
  private static final Set<Id> DEBUFFS = Set.of(Id.minecraft("wither"), Id.minecraft("mining_fatigue"));
  private static final long TICK_MILLIS = 50L;
  private static final Id CUE = StealthDeclarations.cue("cataract");
  private final Map<UUID, Window> windows = new ConcurrentHashMap<>();
  private final Map<UUID, Long> lockouts = new ConcurrentHashMap<>();

  public Cataract(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ink_sac"));
    setInterval(250L);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowTicksByLevel, level) * TICK_MILLIS, 0), 1);
    statLore(v, Format.duration(getConfig().lockoutMillis, 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    BrewingDoses.onDose(getId(), (PlayerRef player, LivingRef target, List<EffectInstance> effects) ->
        brewed(player, target, effects, 1D));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    if (e.isCancelled() || !(e.potion().shooter() instanceof PlayerRef thrower)) {
      return;
    }
    for (Map.Entry<LivingRef, Double> hit : e.affected().entrySet()) {
      if (hit.getValue() > 0D) {
        brewed(thrower, hit.getKey(), e.effects(), hit.getValue());
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AreaEffectCloudApplyEvent e) {
    if (e.isCancelled() || !(e.source() instanceof PlayerRef thrower)) {
      return;
    }
    List<EffectInstance> effects = new ArrayList<>(e.customEffects());
    if (e.basePotion() != null) {
      for (EffectInstance base : AdaptApi.platform().host().registries().potionEffects(e.basePotion())) {
        if (effects.stream().noneMatch((EffectInstance custom) -> custom.type().equals(base.type()))) {
          effects.add(base);
        }
      }
    }
    for (LivingRef target : e.affected()) {
      brewed(thrower, target, effects, 1D);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    close(e.entity().uuid(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID owner = e.player().uuid();
    for (Window window : List.copyOf(windows.values())) {
      if (window.owner.equals(owner)) {
        close(window.mob.uuid(), false);
      }
    }
  }

  /** A brew of {@code owner} reached {@code target} with {@code effects}, each lasting {@code intensity} of its length. */
  private void brewed(PlayerRef owner, LivingRef target, List<EffectInstance> effects, double intensity) {
    int level = getActiveLevel(owner);
    if (level <= 0 || !usable() || !requirementsMet(owner) || !(target instanceof MobRef mob) || mob.isDead()
        || !TargetRules.harmable(this, owner, mob)) {
      return;
    }
    Config c = getConfig();
    int blind = 0;
    int extra = 0;
    for (EffectInstance effect : effects) {
      if (BLINDERS.contains(effect.type())) {
        blind = Math.max(blind, effect.isInfinite() ? Integer.MAX_VALUE : (int) Math.round(effect.durationTicks() * intensity));
      } else if (DEBUFFS.contains(effect.type())) {
        extra += c.extraTicksPerDebuff;
      }
    }
    long now = AdaptApi.clock().millis();
    Window open = windows.get(mob.uuid());
    if (open != null && open.end <= now) {
      close(mob.uuid(), true);
      open = null;
    }
    if (open != null) {
      if (open.owner.equals(owner.uuid()) && extra > 0) {
        open.extra = Math.min(c.maxExtraTicks, open.extra + extra);
        open.end = open.start + (open.base + open.extra) * TICK_MILLIS;
        hold(owner, mob, open, now);
      }
      return;
    }
    Long locked = lockouts.get(mob.uuid());
    if (blind <= 0 || (locked != null && locked > now)) {
      return;
    }
    int base = Math.min(blind, byLevel(c.windowTicksByLevel, level));
    Window window = new Window(owner.uuid(), mob, now, base, Math.min(c.maxExtraTicks, extra));
    window.end = now + (window.base + window.extra) * TICK_MILLIS;
    hold(owner, mob, window, now);
    if (!StealthKit.unseenBy(owner, mob)) {
      return;
    }
    window.fx = Fx.attach(this, mob, new FxCue(CUE, FxArgs.builder().number("height", mob.height()).build()),
        FxKind.AESTHETIC, owner);
    windows.put(mob.uuid(), window);
  }

  /** Marks the mob unseen and quiets hits on it for what is left of the window. */
  private void hold(PlayerRef owner, MobRef mob, Window window, long now) {
    int ticks = (int) Math.max(1L, (window.end - now) / TICK_MILLIS);
    StealthUnseen.mark(mob, owner, ticks);
    StealthCore.quietHit(owner, mob.uuid(), ticks);
  }

  @Override
  public void onTick() {
    long now = AdaptApi.clock().millis();
    for (Window window : List.copyOf(windows.values())) {
      if (window.end <= now || window.mob.isDead() || !window.mob.isValid()) {
        close(window.mob.uuid(), window.end <= now);
      }
    }
    lockouts.values().removeIf((Long until) -> until <= now);
  }

  /** Ends the mob's window; a window that ran out keeps the mob out of reach of the next one. */
  private void close(UUID mob, boolean lockout) {
    Window window = windows.remove(mob);
    if (window == null) {
      return;
    }
    if (window.fx != null) {
      window.fx.end();
    }
    if (lockout) {
      lockouts.put(mob, window.end + getConfig().lockoutMillis);
    }
  }

  /** Whether {@code mob} is inside a window of {@code owner}; read by the tests. */
  boolean blinded(UUID mob, UUID owner) {
    Window window = windows.get(mob);
    return window != null && window.owner.equals(owner) && window.end > AdaptApi.clock().millis();
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  @Override
  public void unregister() {
    for (UUID mob : List.copyOf(windows.keySet())) {
      close(mob, false);
    }
    lockouts.clear();
    super.unregister();
  }

  private static final class Window {
    final UUID owner;
    final MobRef mob;
    final long start;
    final int base;
    int extra;
    long end;
    FxAttach fx;

    Window(UUID owner, MobRef mob, long start, int base, int extra) {
      this.owner = owner;
      this.mob = mob;
      this.start = start;
      this.base = base;
      this.extra = extra;
    }
  }

  @ConfigDescription("Mobs blinded, darkened or nauseated by your own brews cannot see you for a few seconds, and your hits on them count as unseen.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest a creature stays unable to see you from one brew at levels 1, 2 and 3, in ticks.", impact = "Higher values give longer openings.")
    int[] windowTicksByLevel = {100, 140, 180};
    @ConfigDoc(value = "Ticks each Decay or Fatigue brew of yours on the creature adds to its window.", impact = "Higher values reward stacking poisons.")
    int extraTicksPerDebuff = 20;
    @ConfigDoc(value = "Most ticks Decay and Fatigue can add to one window.", impact = "Bounds how long a stacked window runs.")
    int maxExtraTicks = 100;
    @ConfigDoc(value = "How long a creature cannot get another window after one ends, in milliseconds.", impact = "Higher values stop a blinded creature from being held forever.")
    long lockoutMillis = 20_000L;
  }
}

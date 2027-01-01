package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosRoot;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.DoubleAdder;

/**
 * Blocking leading Chronos, second ability: a parried melee attacker is stopped in time. Every hit you land on a stopped
 * mob is held back and lands together, stronger, when the clock restarts. Players are slowed and lose their swing
 * instead, and bosses only slow.
 */
public final class StoppedClock extends ShieldAbility<StoppedClock.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final Map<UUID, Long> lastStopped = new ConcurrentHashMap<>();
  private final Map<UUID, Stop> stopped = new ConcurrentHashMap<>();

  public StoppedClock(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_lantern"), Hook.PARRY);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    stopped.clear();
    lastStopped.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().freezeTicksByLevel, level) * 50D, 1), 1);
    statLore(v, Format.pc(byLevel(getConfig().heldBonusByLevel, level), 0), 2);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && !(hit.damager() instanceof ProjectileRef)) {
      fire(defender, attacker, attacker.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    PlayerRef p = use.player();
    if (target == null || !target.isValid() || target.isDead() || !TargetRules.harmable(this, p, target)) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().millis();
    Long last = lastStopped.get(target.uuid());
    if (last != null && now - last < getConfig().perTargetCooldownMillis) {
      return Outcome.MISSED;
    }
    lastStopped.put(target.uuid(), now);
    if (lastStopped.size() > getConfig().maxTracked) {
      lastStopped.entrySet().removeIf((Map.Entry<UUID, Long> entry) -> now - entry.getValue() > getConfig().perTargetCooldownMillis);
    }
    Config c = getConfig();
    if (target instanceof PlayerRef victim) {
      victim.addEffect(EffectInstance.of(SLOWNESS, c.playerSlowTicks, c.playerSlowAmplifier));
      victim.setAttackStrength(0F);
      stopCue(p, target, c.playerSlowTicks, true);
    } else if (TargetRules.isBoss(target)) {
      target.addEffect(EffectInstance.of(SLOWNESS, c.bossSlowTicks, c.bossSlowAmplifier));
      stopCue(p, target, c.bossSlowTicks, true);
    } else {
      int ticks = byLevel(c.freezeTicksByLevel, use.level());
      ChronosRoot.freeze(target, ticks, c.rootAmplifier);
      Stop stop = new Stop(p, use.level());
      stopped.put(target.uuid(), stop);
      if (!AdaptApi.scheduler().runEntity(target, () -> restart(target, stop), ticks, () -> stopped.remove(target.uuid(), stop))) {
        stopped.remove(target.uuid(), stop);
      }
      stopCue(p, target, ticks, false);
    }
    return Outcome.QUIET;
  }

  /** Your hits on a stopped mob are held back instead of landing. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void hold(EntityDamageByEntityEvent e) {
    if (AbilityDamage.dealing() || !(e.damager() instanceof PlayerRef p) || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    Stop stop = stopped.get(target.uuid());
    if (stop == null || !stop.owner.uuid().equals(p.uuid()) || getActiveLevel(p) <= 0 || !usable()) {
      return;
    }
    stop.held.add(e.damage());
    stop.hits.incrementAndGet();
    e.setCancelled(true);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    stopped.values().removeIf((Stop stop) -> stop.owner.uuid().equals(e.player().uuid()));
  }

  private void restart(LivingRef target, Stop stop) {
    if (!stopped.remove(target.uuid(), stop)) {
      return;
    }
    double held = stop.held.sum();
    int hits = stop.hits.get();
    if (held > 0D && target.isValid() && !target.isDead() && stop.owner.isOnline()) {
      AbilityDamage.deal(target, held * (1D + byLevel(getConfig().heldBonusByLevel, stop.level)), stop.owner);
    }
    GuardFx.cue(this, target, BlockingDeclarations.CUE_CLOCK_RESTART, FxArgs.builder().integer("hits", hits).build(),
        FxPriority.COMBAT, stop.owner, (FxEmitter fx) -> fx
            .dustBurst(SkillMaterial.CHRONOS_BRASS, 6 + 2 * Math.min(hits, 6), 0.4D, 0.8F)
            .chord(Sounds.BLOCK_ANVIL_LAND, 0.7F, 1.2F, Sounds.BLOCK_NOTE_BLOCK_CHIME, 0.6F, 1.5F));
  }

  private void stopCue(PlayerRef p, LivingRef target, int ticks, boolean slowed) {
    GuardFx.cue(this, target, BlockingDeclarations.CUE_STOPPED_CLOCK, FxArgs.builder().integer("ticks", ticks)
            .flag("slowed", slowed).number("width", target.width()).number("height", target.height()).build(),
        FxPriority.COMBAT, p, (FxEmitter fx) -> fx
            .dustRing(SkillMaterial.CHRONOS_SAND, target.width() * 0.8D, 12, 0.7F)
            .sound(Sounds.BLOCK_NOTE_BLOCK_HAT, 0.8F, 1.4F));
  }

  private static final class Stop {
    final PlayerRef owner;
    final int level;
    final DoubleAdder held = new DoubleAdder();
    final AtomicInteger hits = new AtomicInteger();

    Stop(PlayerRef owner, int level) {
      this.owner = owner;
      this.level = level;
    }
  }

  @ConfigDescription("A parried melee attacker is stopped in time; your hits on it are held and land together, stronger, when it thaws.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks a parried mob is stopped at levels 1, 2 and 3.", impact = "Higher values give a longer free combo.")
    int[] freezeTicksByLevel = {30, 40, 50};
    @ConfigDoc(value = "Extra damage on the held hits when they land, at levels 1, 2 and 3.", impact = "Higher values make the burst hit harder.")
    double[] heldBonusByLevel = {0.25D, 0.35D, 0.5D};
    @ConfigDoc(value = "Time before the same mob can be stopped again, in milliseconds.", impact = "Lower values let chain parries lock one mob.")
    long perTargetCooldownMillis = 6_000L;
    @ConfigDoc(value = "Slowness amplifier that holds a mob where this platform cannot stop its time.", impact = "Higher values hold it more firmly.")
    int rootAmplifier = 10;
    @ConfigDoc(value = "Ticks a parried player is slowed.", impact = "Higher values slow players longer.")
    int playerSlowTicks = 20;
    @ConfigDoc(value = "Slowness amplifier on a parried player; 2 is Slowness III.", impact = "Higher values slow players harder.")
    int playerSlowAmplifier = 2;
    @ConfigDoc(value = "Ticks a parried boss is slowed instead of stopped.", impact = "Higher values slow bosses longer.")
    int bossSlowTicks = 40;
    @ConfigDoc(value = "Slowness amplifier on a parried boss.", impact = "Higher values slow bosses harder.")
    int bossSlowAmplifier = 2;
    @ConfigDoc(value = "Most mobs remembered for the per-target limit before old ones are forgotten.", impact = "Caps memory in long fights.")
    int maxTracked = 256;
  }
}

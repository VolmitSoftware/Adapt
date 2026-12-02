package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Stealth, third ability: Earth Mover used while you are undetected hits every mob it throws with
 * Assassinate's multiplier. The cooldown starts with the first mob of the wave and the rest of that wave shares it.
 */
public final class AmbushLaunch extends PairAbility<AmbushLaunch.Config> {
  private Subscription waveHook = Subscription.NONE;

  private static final long WAVE_MILLIS = 1500L;
  private final Launches launches = new Launches();
  private final Map<UUID, Wave> waves = new ConcurrentHashMap<>();

  private record Wave(double multiplier, long until) {
  }

  public AmbushLaunch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(multiplier(level), 2), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    waveHook = launches.follow(this);
  }

  @Override
  public void unregister() {
    waveHook.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      launches.watch(e);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = launches.launcher(e);
    if (player == null || getActiveLevel(player) <= 0 || !(e.entity() instanceof LivingRef target)
        || !undetected(player, target)) {
      return;
    }
    Wave wave = waves.get(player.uuid());
    if (wave != null && wave.until() >= System.currentTimeMillis()) {
      strike(player, e, wave.multiplier());
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    launches.forget(e.player().uuid());
    waves.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    double multiplier = multiplier(use.level());
    waves.put(use.player().uuid(), new Wave(multiplier, System.currentTimeMillis() + WAVE_MILLIS));
    strike(use.player(), e, multiplier);
    return Outcome.INSTANT;
  }

  private void strike(PlayerRef player, EntityDamageByEntityEvent e, double multiplier) {
    e.setDamage(Math.min(getConfig().maxDamage, e.damage() * multiplier));
    ExcavationFidelity.cue(this, e.entity().location().add(0D, 1D, 0D), "ambush_launch", FxArgs.EMPTY,
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.SWEEP_ATTACK, 1, 0, 0, 0, 0, 0)
            .particle(Particles.CRIT, 8, 0, 0.3D, 0, 0.3D, 0.1D));
  }

  /** Whether {@code target} cannot see the player: Stealth's detection rules, else it is not hunting the player. */
  private static boolean undetected(PlayerRef player, LivingRef target) {
    StealthCore core = PairAbility.owned(StealthCore.ID, StealthCore.class);
    if (core != null && core.isEnabled()) {
      return core.unseenBy(player, target);
    }
    return player.isSneaking() && !(target instanceof MobRef mob && mob.target() != null
        && mob.target().uuid().equals(player.uuid()));
  }

  double multiplier(int level) {
    return 1D + ((getConfig().assassinateMultiplier - 1D) * byLevel(getConfig().shareByLevel, level));
  }

  @ConfigDescription("Earth Mover used while undetected hits every thrown mob with Assassinate's multiplier.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Assassinate damage multiplier the ambush draws on.", impact = "Higher values make ambush launches hit harder.")
    double assassinateMultiplier = 2.3D;
    @ConfigDoc(value = "Share of that multiplier an ambush launch applies at levels 1, 2 and 3.", impact = "Higher values bring the launch closer to a full assassination.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Most damage one ambushed mob can take from the launch.", impact = "Lower values cap strong shovels sooner.")
    double maxDamage = 30D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 16_000L, 12_000L};
    }
  }
}

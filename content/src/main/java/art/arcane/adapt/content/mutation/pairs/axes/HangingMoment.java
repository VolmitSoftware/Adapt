package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Chronos, first ability: what your Ground Smash launches hangs frozen at the top of its arc, as if
 * caught in a Stasis Field, so you can cleave it before it falls.
 */
public final class HangingMoment extends PairAbility<HangingMoment.Config> {
  private final Map<UUID, Integer> hanging = new ConcurrentHashMap<>();
  private final SmashLanding landing = new SmashLanding(this, this::launched);

  public HangingMoment(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("daylight_detector"));
  }

  @Override
  protected void onRuntimeActivated() {
    landing.listen();
  }

  @Override
  public void unregister() {
    landing.close();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().hangMillisByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerToggleSneakEvent e) {
    landing.sneak(e, getActiveLevel(e.player()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    SmashLanding.Smash smash = landing.lands(e, getActiveLevel(player));
    if (smash != null && !fire(player, null, player.location(), false, smash)) {
      landing.smash(player, player.location(), smash);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    landing.forget(e.player().uuid());
    hanging.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    SmashLanding.Smash smash = context(SmashLanding.Smash.class);
    if (smash == null || AxesKit.around(use.player(), use.center(), smash.radius()).isEmpty()) {
      return Outcome.MISSED;
    }
    hanging.put(use.player().uuid(), use.level());
    landing.smash(use.player(), use.center(), smash);
    return Outcome.INSTANT;
  }

  private void launched(PlayerRef player, List<LivingRef> hits) {
    Integer level = hanging.remove(player.uuid());
    if (level == null) {
      return;
    }
    int hold = (int) (byLevel(getConfig().hangMillisByLevel, level) / 50L);
    for (LivingRef target : hits) {
      AdaptApi.scheduler().runEntity(target, () -> freeze(player, target, hold), getConfig().apexTicks);
    }
  }

  private void freeze(PlayerRef player, LivingRef target, int hold) {
    if (!target.isValid() || target.isDead()) {
      return;
    }
    TimePort time = TimePort.current();
    if (time.entitiesAvailable() && time.scale(target, 0D, hold)) {
      AxesKit.cue(this, target, AxesDeclarations.CUE_CLOCK_RING, FxArgs.builder().number("ticks", hold).build(),
          FxPriority.COMBAT, player, () -> {
          });
      return;
    }
    TemporalFreezeRegistry.Lease lease = TemporalFreezeRegistry.acquire(target);
    TemporalFreezeRegistry.stamp(target, lease);
    target.setGravity(false);
    target.setVelocity(Vec3.ZERO);
    GearRigs.clock(this, target.location().add(0D, target.height() * 0.5D, 0D), 0.7D, Math.max(10, hold), FxKind.AESTHETIC, player, GearRigs.EVERYONE);
    AdaptApi.scheduler().runEntity(target, () -> TemporalFreezeRegistry.release(target, lease, Vec3.ZERO), hold,
        () -> TemporalFreezeRegistry.forget(target.uuid()));
  }

  /** A creature saved mid-hang (unload, crash) gets its gravity back as it loads. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEntitiesEvent e) {
    TemporalFreezeRegistry.thaw(e);
  }

  @ConfigDescription("What your Ground Smash launches hangs frozen at the top of its arc for a moment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long launched creatures hang at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give more time to strike.")
    long[] hangMillisByLevel = {1_000L, 1_500L, 2_000L};
    @ConfigDoc(value = "Ticks after the smash the creatures reach the top of the arc.", impact = "Raise it if they freeze on the way up.")
    long apexTicks = 6L;

    public Config() {
      cooldownMillisByLevel = new long[]{14_000L, 12_000L, 10_000L};
    }
  }
}

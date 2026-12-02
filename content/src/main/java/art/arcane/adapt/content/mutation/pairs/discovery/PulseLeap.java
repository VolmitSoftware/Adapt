package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.CueTimelines;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryCartographerPulse;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Discovery leading Kinetics, first ability: a Cartographer Pulse also launches you toward the structure it found and
 * holds you in a drifting hang, as Terminal Toggle's, until you land.
 */
public final class PulseLeap extends PairAbility<PulseLeap.Config> {
  private Subscription pulseHook = Subscription.NONE;

  private static final String SLOT = "hang";
  private final StatWatch pulses = new StatWatch();
  private final Map<UUID, Boolean> hanging = playerState();

  public PulseLeap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("feather"));
    needs(PlatformNeed.attribute(Attributes.GRAVITY));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(launch(level), 0), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    if (PairFinds.pulseClick(e)) {
      beforePulse(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerInteractEvent e) {
    if (PairFinds.pulseClick(e)) {
      afterPulse(e.player());
    }
  }

  private void beforePulse(PlayerRef player) {
    if (getActiveLevel(player) > 0) {
      pulses.before(player.uuid(), statOf(player, StatWatch.PULSES));
    }
  }

  private void afterPulse(PlayerRef player) {
    if (pulses.rose(player.uuid(), statOf(player, StatWatch.PULSES))) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!hanging.isEmpty() && player.isOnGround() && hanging.remove(player.uuid()) != null) {
      AdaptAttributeService.get().remove(player, getId().toString(), SLOT, Attributes.GRAVITY);
    }
  }

  @Override
  protected void onRuntimeActivated() {
    Subscription before = DiscoveryCartographerPulse.PRESSES.before(this, this::beforePulse);
    Subscription after = DiscoveryCartographerPulse.PRESSES.after(this, this::afterPulse);
    pulseHook = () -> {
      before.cancel();
      after.cancel();
    };
  }

  @Override
  public void unregister() {
    pulseHook.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    pulses.forget(e.player().uuid());
    if (hanging.remove(e.player().uuid()) != null) {
      AdaptAttributeService.get().remove(e.player(), getId().toString(), SLOT, Attributes.GRAVITY);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc target = PairFinds.pulseTarget(player);
    if (target == null) {
      return Outcome.MISSED;
    }
    Loc from = player.location();
    Vec3 flat = new Vec3(target.x() - from.x(), 0D, target.z() - from.z());
    if (flat.lengthSquared() < 1.0E-4D) {
      return Outcome.MISSED;
    }
    double speed = Math.sqrt(launch(use.level())) * getConfig().speedPerRootBlock;
    MotionPort motion = MotionLedger.port();
    if (motion.available()) {
      Vec3 bearing = flat.normalize();
      motion.grant(player, DiscoveryDeclarations.KERNEL_PULSE_LEAP, new MotionTuning(use.level(), Map.of("dirX", bearing.x(),
          "dirZ", bearing.z(), "speed", speed, "lift", getConfig().lift, "gravityCut", getConfig().gravityCut,
          "maxHangTicks", (double) getConfig().maxHangTicks)));
      motion.charge(player, DiscoveryDeclarations.KERNEL_PULSE_LEAP, 1, 0);
      CueTimelines.follow(this, player, DiscoveryDeclarations.CUE_INK_LINE, FxKind.AESTHETIC, player, getConfig().maxHangTicks,
          () -> fx(from, FxPriority.TRANSITION, FxKind.AESTHETIC, player).ring(Particles.CLOUD, 0.8D, 12, 0.1D));
      return Outcome.lasting(player, getConfig().maxHangTicks);
    }
    player.setVelocity(flat.normalize().multiply(speed).withY(getConfig().lift));
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.GRAVITY, -getConfig().gravityCut,
        AttributeOperation.ADD_MULTIPLIED_TOTAL, getConfig().maxHangTicks);
    hanging.put(player.uuid(), true);
    fx(from, FxPriority.TRANSITION, FxKind.AESTHETIC, player).ring(Particles.CLOUD, 0.8D, 12, 0.1D);
    return Outcome.lasting(player, getConfig().maxHangTicks);
  }

  double launch(int level) {
    return Math.max(1D, byLevel(getConfig().launchBlocksByLevel, level));
  }

  @ConfigDescription("A Cartographer Pulse launches you toward its structure in a drifting hang until you land.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks of launch at levels 1, 2 and 3.", impact = "Higher values throw you farther.")
    double[] launchBlocksByLevel = {6D, 9D, 12D};
    @ConfigDoc(value = "Horizontal speed per square root of the launch blocks.", impact = "Higher values throw you faster.")
    double speedPerRootBlock = 0.35D;
    @ConfigDoc(value = "Upward speed of the launch.", impact = "Higher values arc the launch higher.")
    double lift = 0.6D;
    @ConfigDoc(value = "Share of gravity taken away while you hang.", impact = "Higher values glide longer.")
    double gravityCut = 0.6D;
    @ConfigDoc(value = "Longest hang, in ticks, in case you never touch the ground.", impact = "Higher values let the hang last longer.")
    int maxHangTicks = 200;

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 45_000L, 30_000L};
    }
  }
}

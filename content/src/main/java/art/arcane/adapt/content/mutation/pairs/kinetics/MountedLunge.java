package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import java.util.Map;

/** Kinetics leading Taming, second ability: a Lunge spear jab on your own horse carries the horse with you. */
public final class MountedLunge extends PairAbility<MountedLunge.Config> {
  // A 0.1-block lift gives the horse three ticks of air drag before ground friction takes over.
  // A stationary rider on level stone travels about 3.4 blocks per unit of launch speed.
  private static final double GROUND_CARRY = 3.39D;
  private static final Id LUNGE = Id.minecraft("lunge");

  public MountedLunge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_horse_armor"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().dashBlocksByLevel, level), 0), 1);
  }

  /** Vanilla never lunges from a saddle, so the jab of a Lunge spear stands in for the lunge. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerAnimationEvent e) {
    PlayerRef p = e.player();
    if (e.isCancelled() || e.animation() != PlayerAnimationEvent.Animation.ARM_SWING
        || !ItemKinds.isSpear(p.inventory().mainHand()) || p.inventory().mainHand().enchantmentLevel(LUNGE) <= 0
        || getActiveLevel(p) <= 0) {
      return;
    }
    EntityRef vehicle = p.vehicle();
    if (vehicle instanceof LivingRef mount && p.uuid().equals(mount.tameOwner())) {
      fire(p, mount, p.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef mount = use.target();
    Vec3 look = p.location().direction().withY(0D);
    if (mount == null || !mount.isValid() || !p.uuid().equals(mount.tameOwner()) || look.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    double speed = byLevel(getConfig().dashBlocksByLevel, use.level()) / GROUND_CARRY;
    if (!Double.isFinite(speed) || speed <= 0D) {
      return Outcome.MISSED;
    }
    MotionPort port = MotionLedger.port();
    if (port.available()) {
      AccentPort.current().play(mount, AccentPort.Accent.REAR);
      port.grant(p, KineticsMotionIds.KERNEL_MOUNT_LUNGE, new MotionTuning(use.level(), Map.of("speed", speed)));
      port.charge(p, KineticsMotionIds.KERNEL_MOUNT_LUNGE, 1, 0);
      return Outcome.INSTANT;
    }
    Vec3 heading = look.normalize();
    Vec3 dash = heading.multiply(speed).withY(Math.max(0.1D, mount.velocity().y()));
    if (!p.sendMountMotion(mount, dash)) {
      AdaptApi.scheduler().runEntity(mount, () -> {
        if (mount.isValid() && p.uuid().equals(mount.tameOwner())
            && mount.passengers().stream().anyMatch(passenger -> p.uuid().equals(passenger.uuid()))) {
          mount.setVelocity(dash);
        }
      });
    }
    FxCue surge = new FxCue(KineticsMotionIds.CUE_MOUNT_SURGE, KineticsKit.args(this).vector("direction", heading).build());
    cue(mount.location(), surge, FxPriority.GAMEPLAY, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx.particle(Particles.CLOUD, 3, 0, 0.1D, 0, 0.24D, 0.02D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Lunge spear jab while riding your own horse carries the horse along the dash.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Dash length at levels 1, 2 and 3, in blocks.", impact = "Higher values carry the horse farther.")
    double[] dashBlocksByLevel = {4D, 6D, 8D};

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}

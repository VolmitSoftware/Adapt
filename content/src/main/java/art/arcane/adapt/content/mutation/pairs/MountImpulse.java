package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Vec3;

import java.util.function.UnaryOperator;

/** Pushes a ridden mount. The rider's client steers it, and the server's own velocity for such a mount is dropped. */
public final class MountImpulse {
  /** Share of a step that is left after ground friction, and in the air. */
  private static final double GROUND_CARRY = 0.546D;
  private static final double AIR_CARRY = 0.91D;

  private MountImpulse() {
  }

  /** Replaces the mount's motion with {@code change} of its present motion. */
  public static void apply(PlayerRef rider, EntityRef mount, UnaryOperator<Vec3> change) {
    if (!rider.sendMountMotion(mount, change.apply(carried(rider.movement(), mount.isOnGround())))) {
      mount.setVelocity(change.apply(mount.velocity()));
    }
  }

  private static Vec3 carried(Vec3 step, boolean onGround) {
    return step.multiply(onGround ? GROUND_CARRY : AIR_CARRY).withY(onGround ? 0D : step.y());
  }
}

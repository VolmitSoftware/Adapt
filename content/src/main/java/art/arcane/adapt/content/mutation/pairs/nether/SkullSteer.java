package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Vec3;

/** Turns a flying skull, vanilla or Adapt's own thrown one, a little toward a target every few ticks, keeping its speed. */
public final class SkullSteer {
  static final int PERIOD_TICKS = 2;

  private SkullSteer() {
  }

  /** Steers {@code skull} toward {@code target} for at most {@code ticks}, turning by {@code turn} (0 to 1) a step. */
  public static void steer(EntityRef skull, LivingRef target, double turn, int ticks) {
    AdaptApi.scheduler().runEntity(skull, () -> step(skull, target, turn, ticks), PERIOD_TICKS);
  }

  /** The skull's velocity one step on: its own direction bent toward the target by {@code turn}. */
  static Vec3 bend(Vec3 velocity, Vec3 from, Vec3 to, double turn) {
    double speed = velocity.length();
    Vec3 aim = to.subtract(from);
    if (speed <= 1.0E-6D || aim.lengthSquared() <= 1.0E-6D) {
      return velocity;
    }
    Vec3 blended = velocity.normalize().multiply(1D - turn).add(aim.normalize().multiply(turn));
    return blended.lengthSquared() <= 1.0E-6D ? velocity : blended.normalize().multiply(speed);
  }

  private static void step(EntityRef skull, LivingRef target, double turn, int ticks) {
    if (ticks <= 0 || !skull.isValid() || skull.isDead() || !target.isValid() || target.isDead()
        || !skull.location().sameWorld(target.location())) {
      return;
    }
    Vec3 aimAt = target.location().position().add(0D, target.height() * 0.5D, 0D);
    skull.setVelocity(bend(skull.velocity(), skull.location().position(), aimAt, turn));
    AdaptApi.scheduler().runEntity(skull, () -> step(skull, target, turn, ticks - PERIOD_TICKS), PERIOD_TICKS);
  }
}

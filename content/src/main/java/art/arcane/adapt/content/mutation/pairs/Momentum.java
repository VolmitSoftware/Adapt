package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/** Transfer the component of real horizontal travel directed into a strike. */
public final class Momentum {
  private static final double TICKS_PER_SECOND = 20D;

  private Momentum() {
  }

  /** A fraction from zero at walking speed to one at full speed. Backpedalling and teleport steps earn nothing. */
  public static double approach(PlayerRef player, Vec3 toward, double startsAt, double fullAt) {
    Vec3 horizontal = toward.withY(0D);
    if (player.isFlying() || horizontal.lengthSquared() < 1.0E-6D || fullAt <= startsAt) {
      return 0D;
    }
    Vec3 direction = horizontal.normalize();
    double speed = Math.max(along(player.movement(), direction), along(player.velocity(), direction)) * TICKS_PER_SECOND;
    return Math.clamp((speed - startsAt) / (fullAt - startsAt), 0D, 1D);
  }

  /** A solid backstop within one block of the target, on the far side of this impact. */
  public static boolean backed(LivingRef target, Vec3 direction) {
    Vec3 horizontal = direction.withY(0D);
    if (horizontal.lengthSquared() < 1.0E-6D) {
      return false;
    }
    Loc check = target.location().add(horizontal.normalize().multiply(0.95D));
    if (!AdaptApi.scheduler().owns(check) || !target.world().isChunkLoaded(check.blockX() >> 4, check.blockZ() >> 4)) {
      return false;
    }
    return target.world().blockAt(check.add(0D, 0.4D, 0D)).isSolid()
        || target.world().blockAt(check.add(0D, Math.min(1.25D, target.height() * 0.85D), 0D)).isSolid();
  }

  /** Send a free, hostile target away after vanilla knockback has finished. */
  public static void drive(PairAbility<?> owner, PlayerRef player, LivingRef target, Vec3 direction, double force, double lift) {
    Vec3 horizontal = direction.withY(0D);
    if (horizontal.lengthSquared() < 1.0E-6D || !TargetRules.harmable(owner, player, target)
        || !TargetRules.movable(player, target)) {
      return;
    }
    Vec3 push = horizontal.normalize().multiply(Math.clamp(force, 0D, 2.4D)).withY(Math.clamp(lift, 0D, 1.2D));
    AdaptApi.scheduler().runEntity(target, () -> {
      if (player.isOnline() && target.isValid() && !target.isDead() && player.location().sameWorld(target.location())
          && AdaptApi.scheduler().owns(player) && TargetRules.harmable(owner, player, target) && TargetRules.movable(player, target)) {
        target.setVelocity(push);
      }
    }, 1L);
  }

  private static double along(Vec3 movement, Vec3 direction) {
    Vec3 step = movement.withY(0D);
    return step.lengthSquared() > 16D ? 0D : step.x() * direction.x() + step.z() * direction.z();
  }
}

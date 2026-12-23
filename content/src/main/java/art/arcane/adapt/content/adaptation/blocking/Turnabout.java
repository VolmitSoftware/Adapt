package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/**
 * The Mastery of Perfect Guard, Counter Guard and Mirror Block: Perfect Guard's timing is easier and a parried arrow
 * flies back at its shooter.
 */
public final class Turnabout {
  public static final Id ID = Id.adapt("blocking/turnabout");
  public static final List<Id> MEMBERS = List.of(BlockingPerfectGuard.ID, BlockingCounterGuard.ID, BlockingMirrorBlock.ID);
  private static final Id TRIDENT = Id.minecraft("trident");
  private static final double LEAST_SPEED = 1.5D;

  private Turnabout() {
  }

  /** How many milliseconds longer {@code defender}'s Perfect Guard window is. */
  static long easing(BlockingPerfectGuard guard, PlayerRef defender) {
    return guard.mastery(defender, ID) ? Math.max(0L, guard.getConfig().masteryTurnaboutWindowMillis) : 0L;
  }

  /**
   * Whether Perfect Guard parries this projectile and sends it back, so Mirror Block leaves it to Perfect Guard instead
   * of mirroring it first.
   */
  static boolean returns(PlayerRef defender, ProjectileRef projectile, long now) {
    return AdaptApi.content().adaptation(BlockingPerfectGuard.ID).orElse(null) instanceof BlockingPerfectGuard guard
        && returnable(guard, defender, projectile) && guard.parries(defender, projectile, now);
  }

  /**
   * Sends an arrow {@code defender} parried back at the creature that shot it, as the defender's own shot. The server
   * reverses and damps an arrow whose hit was refused right after the damage event, so the return waits a tick.
   */
  static void sendBack(BlockingPerfectGuard guard, PlayerRef defender, EntityRef damager) {
    if (!(damager instanceof ProjectileRef projectile) || !returnable(guard, defender, projectile)
        || !(projectile.shooter() instanceof LivingRef shooter)) {
      return;
    }
    double speed = Math.max(LEAST_SPEED, projectile.velocity().length());
    AdaptApi.scheduler().runEntity(projectile, () -> {
      if (!projectile.isValid() || !shooter.isValid()) {
        return;
      }
      Vec3 aim = shooter.location().position().add(0D, shooter.height() * 0.5D, 0D).subtract(projectile.location().position());
      if (aim.lengthSquared() < 1.0E-6D) {
        return;
      }
      RangedProjectiles.redirect(projectile, defender);
      projectile.setVelocity(aim.normalize().multiply(speed));
      RangedProjectiles.resend(projectile, defender);
    }, 1L);
  }

  private static boolean returnable(BlockingPerfectGuard guard, PlayerRef defender, ProjectileRef projectile) {
    return !TRIDENT.equals(projectile.type()) && RangedProjectiles.isArrowLike(projectile)
        && projectile.shooter() instanceof LivingRef shooter && !shooter.uuid().equals(defender.uuid())
        && !BlockingMirror.reflected(projectile) && guard.mastery(defender, ID);
  }
}

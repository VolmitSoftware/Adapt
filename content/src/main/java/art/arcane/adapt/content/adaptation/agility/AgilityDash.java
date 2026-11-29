package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Vec3;

/** The dash: a flat horizontal throw along the look direction with a little lift. */
public final class AgilityDash {
  private static final double AIR_KEEP = 0.91D;
  private static final double GROUND_KEEP = 0.6D * AIR_KEEP;
  private static final double GRAVITY = 0.08D;
  private static final double DRAG = 0.98D;

  private AgilityDash() {
  }

  /** Airborne on foot in survival or adventure, not flying, gliding, swimming or climbing. */
  public static boolean eligible(PlayerRef p) {
    GameMode mode = p.gameMode();
    if (mode != GameMode.SURVIVAL && mode != GameMode.ADVENTURE) {
      return false;
    }

    return !p.isOnGround()
        && !p.isFlying()
        && !p.isGliding()
        && !p.isSwimming()
        && !p.isClimbing()
        && p.vehicle() == null;
  }

  /** The horizontal look direction, or null when looking straight up or down. */
  public static Vec3 direction(PlayerRef p) {
    Vec3 direction = p.location().direction().withY(0);
    return direction.lengthSquared() <= 1.0E-4D ? null : direction.normalize();
  }

  /**
   * Throws the player along {@code direction}. {@code force} is the airborne throw, which coasts about {@code force}
   * divided by 0.09 blocks; from the ground the player leaves with {@code upwardLift} and a throw scaled so friction
   * leaves the same distance.
   */
  public static void launch(Adaptation<?> owner, PlayerRef p, Vec3 direction, double force, double upwardLift) {
    if (p.isOnGround()) {
      double grounded = force * (1D / (1D - AIR_KEEP)) / groundCarry(upwardLift);
      p.setVelocity(new Vec3(direction.x() * grounded, upwardLift, direction.z() * grounded));
    } else {
      double liftedY = Math.max(p.velocity().y(), -0.15D) + upwardLift;
      p.setVelocity(new Vec3(direction.x() * force, liftedY, direction.z() * force));
    }
    p.setFallDistance(0F);

    AgilityAirDash.dashFx(owner, p, direction);
  }

  /** Blocks a one block per tick throw from flat ground covers with no key held, stepped like the client moves it. */
  static double groundCarry(double lift) {
    double speed = 1D;
    double vertical = Math.max(0D, lift);
    double height = 0D;
    boolean grounded = true;
    double carry = 0D;
    while (speed > 1.0E-4D) {
      carry += speed;
      speed *= grounded ? GROUND_KEEP : AIR_KEEP;
      height += vertical;
      grounded = height <= 0D;
      vertical = grounded ? 0D : (vertical - GRAVITY) * DRAG;
      height = Math.max(0D, height);
    }
    return carry;
  }
}

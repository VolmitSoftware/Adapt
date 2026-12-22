package art.arcane.adapt.api.world;

import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

/**
 * The path of one flown item, shared by the client's item models and the plain display rig so every tier flies it the
 * same way: a straight run with a parabolic lift of {@code arc} at the middle, a turn from {@link FlyInSpec.Orientation}
 * and a shrink over the last {@link #SHRINK_TICKS} into an end that takes it.
 */
@ApiStatus.Experimental
public final class FlyInPath {
  public static final double HAND_HEIGHT = 0.9D;
  public static final double HAND_SIDE = 0.35D;
  public static final double HAND_FORWARD = 0.3D;
  public static final int SHRINK_TICKS = 3;
  public static final int STAGGER_TICKS = 2;
  /** Radians a {@link FlyInSpec.Orientation#SPIN} item turns each tick: 18 degrees. */
  public static final double SPIN_PER_TICK = Math.PI / 10.0D;
  /** Model scale of a flown item: a flat item half a block across, a block a quarter, as a dropped item. */
  public static final double ITEM_SCALE = 0.5D;
  private static final double MOUTH_HEIGHT = 0.85D;
  private static final double MOUTH_REACH = 0.75D;
  private static final Quat TIP_TO_X = Quat.axisAngle(0.0F, 0.0F, 1.0F, (float) (-Math.PI / 4.0D));

  private FlyInPath() {
  }

  /**
   * Where a flight to an entity lands. {@code feet} is where it stands, {@code bodyYaw} and {@code headYaw} are
   * Minecraft yaws in degrees (0 faces +Z), {@code eyeHeight} and {@code width} its size. {@code leftHanded} swaps the
   * hand sides. {@link FlyInSpec.FlightEnd#POINT} lands on {@code feet}.
   */
  public static Vec3 end(FlyInSpec.FlightEnd end, Vec3 feet, double bodyYaw, double headYaw, double eyeHeight,
                         double width, boolean leftHanded) {
    return switch (end) {
      case HAND -> hand(feet, bodyYaw, leftHanded ? -1.0D : 1.0D);
      case OFF_HAND -> hand(feet, bodyYaw, leftHanded ? 1.0D : -1.0D);
      case MOUTH -> feet.add(forward(headYaw).multiply(width * MOUTH_REACH)).add(0.0D, eyeHeight * MOUTH_HEIGHT, 0.0D);
      case POINT -> feet;
    };
  }

  /** Whether a flight shrinks into its end: every end of an entity flight, and {@code POINT} of a spot flight. */
  public static boolean shrinks(FlyInSpec.FlightEnd end, boolean toEntity) {
    return toEntity || end == FlyInSpec.FlightEnd.POINT;
  }

  /** The point {@code progress} (0 to 1) of the way from {@code from} to {@code to}, lifted by the arc. */
  public static Vec3 at(Vec3 from, Vec3 to, double arc, double progress) {
    double lift = arc * 4.0D * progress * (1.0D - progress);
    return from.add(to.subtract(from).multiply(progress)).add(0.0D, lift, 0.0D);
  }

  /** The unit direction of travel at {@code progress}; straight up for a flight that does not move. */
  public static Vec3 tangent(Vec3 from, Vec3 to, double arc, double progress) {
    Vec3 along = to.subtract(from).add(0.0D, arc * 4.0D * (1.0D - (2.0D * progress)), 0.0D);
    double length = along.length();
    return length < 1.0E-9D ? Vec3.UP : along.multiply(1.0D / length);
  }

  /** The model scale {@code elapsed} ticks into a flight of {@code travel}: full, then down to 0 at the end when it shrinks. */
  public static double scale(double elapsed, int travel, boolean shrinks) {
    if (!shrinks) {
      return ITEM_SCALE;
    }
    double window = Math.min(SHRINK_TICKS, Math.max(1, travel));
    return ITEM_SCALE * Math.max(0.0D, Math.min(1.0D, (travel - elapsed) / window));
  }

  /**
   * The model's rotation {@code elapsed} ticks in. A spin turns about the vertical from the heading by
   * {@code spinPerTick} a tick; nose first turns the sprite's top-right tip onto {@code tangent}.
   */
  public static Quat turn(FlyInSpec.Orientation orientation, Vec3 tangent, double elapsed, double spinPerTick) {
    if (orientation == FlyInSpec.Orientation.NOSE_FIRST) {
      return DisplayRig.multiply(along(tangent), TIP_TO_X);
    }
    double heading = Math.atan2(tangent.x(), tangent.z());
    return Quat.axisAngle(0.0F, 1.0F, 0.0F, (float) (heading + (elapsed * spinPerTick)));
  }

  private static Quat along(Vec3 tangent) {
    Vec3 up = Vec3.UP.subtract(tangent.multiply(tangent.dot(Vec3.UP)));
    if (up.length() < 1.0E-6D) {
      up = new Vec3(0.0D, 0.0D, 1.0D).subtract(tangent.multiply(tangent.z()));
    }
    Vec3 y = up.normalize();
    return DisplayRig.basis(tangent, y, tangent.cross(y));
  }

  private static Vec3 hand(Vec3 feet, double bodyYaw, double side) {
    Vec3 forward = forward(bodyYaw);
    Vec3 right = new Vec3(-forward.z(), 0.0D, forward.x());
    return feet.add(right.multiply(HAND_SIDE * side)).add(forward.multiply(HAND_FORWARD)).add(0.0D, HAND_HEIGHT, 0.0D);
  }

  private static Vec3 forward(double yaw) {
    double radians = Math.toRadians(yaw);
    return new Vec3(-Math.sin(radians), 0.0D, Math.cos(radians));
  }
}

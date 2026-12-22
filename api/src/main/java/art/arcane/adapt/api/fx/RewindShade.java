package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

import java.util.List;

/** An observer's glimpse of a past stride, in blocks relative to the player's feet. */
@ApiStatus.Experimental
public final class RewindShade {
  public static final int LIMIT = 6;
  public static final int LIFE = 40;
  public static final int GAP = 3;
  public static final int FADE = 14;
  public static final int DURATION = (LIMIT - 1) * GAP + LIFE;

  private RewindShade() {
  }

  /** A shade stands at full strength, then thins out over its last {@link #FADE} ticks. */
  public static double strength(int age) {
    return Math.max(0, Math.min(1, (double) (LIFE - age) / FADE));
  }

  public static List<Transform> pose(double yaw, double pitch, double stride) {
    Quat facing = Quat.axisAngle(0, 1, 0, (float) -Math.toRadians(yaw));
    return List.of(
        part(facing, 0, 1.50, 0.48, 0.48, 0.48, 0.22, Math.toRadians(pitch)),
        part(facing, 0, 1.49, 0.49, 0.74, 0.25, -0.37, 0),
        part(facing, -0.37, 1.46, 0.235, 0.73, 0.235, -0.33, stride),
        part(facing, 0.37, 1.46, 0.235, 0.73, 0.235, -0.33, -stride),
        part(facing, -0.125, 0.75, 0.24, 0.75, 0.24, -0.375, -stride),
        part(facing, 0.125, 0.75, 0.24, 0.75, 0.24, -0.375, stride));
  }

  private static Transform part(Quat facing, double x, double y, double w, double h, double d, double offset, double angle) {
    Quat rotation = DisplayRig.multiply(facing, Quat.axisAngle(1, 0, 0, (float) angle));
    Vec3 center = DisplayRig.rotate(facing, new Vec3(x, y, 0))
        .add(DisplayRig.rotate(rotation, new Vec3(0, offset, 0)));
    return new Transform(center, rotation, new Vec3(w, h, d), Quat.IDENTITY);
  }
}

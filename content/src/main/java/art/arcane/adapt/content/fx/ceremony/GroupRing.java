package art.arcane.adapt.content.fx.ceremony;

import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The figure of a masterwork group that gained a level: its members' icons appear in a ring at the player's feet, turn
 * once round them while they rise past the head, and shrink away. Pure geometry.
 */
public final class GroupRing {
  /** The most icons one ring holds. */
  public static final int MOST = 12;
  public static final int LENGTH = 40;
  public static final int STEP = 2;
  private static final int GROWN = 8;
  private static final int RISEN = 30;
  private static final double RADIUS = 1.3D;
  private static final double SIZE = 0.45D;
  private static final double GONE = 0.01D;

  private GroupRing() {
  }

  /** Where icon {@code part} of {@code count} is at {@code tick}, relative to the player's feet. */
  public static Transform pose(int part, int count, int tick) {
    double rise = ease(span(tick, 0, RISEN));
    double size = tick <= GROWN ? GONE + ((SIZE - GONE) * ease(span(tick, 0, GROWN)))
        : tick <= RISEN ? SIZE : Math.max(GONE, SIZE * (1D - ease(span(tick, RISEN, LENGTH))));
    double angle = ((Math.PI * 2D * part) / Math.max(1, count)) + (Math.PI * 2D * rise);
    Vec3 at = new Vec3(Math.cos(angle) * RADIUS, 0.3D + (1.9D * rise), Math.sin(angle) * RADIUS);
    Quat facing = Quat.axisAngle(0F, 1F, 0F, (float) -(angle + (Math.PI / 2D)));
    return new Transform(at, facing, new Vec3(size, size, size), Quat.IDENTITY);
  }

  private static double ease(double value) {
    double clamped = Math.max(0D, Math.min(1D, value));
    return clamped * clamped * (3D - (2D * clamped));
  }

  private static double span(int tick, int from, int to) {
    return to <= from ? 1D : Math.max(0D, Math.min(1D, (double) (tick - from) / (to - from)));
  }
}

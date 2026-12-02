package art.arcane.adapt.api.motion;

import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

import java.util.Optional;

/**
 * The moving player as a kernel sees it. Position is in world space; velocity, contact and offsets are in the local
 * frame of {@link #orientation()}, where down is always negative Y, so a kernel works unchanged on a wall or ceiling.
 */
@ApiStatus.Experimental
public interface MotionBody {
  enum Fluid {
    NONE, WATER, LAVA
  }

  Vec3 position();

  Vec3 velocity();

  boolean onGround();

  boolean sprinting();

  Fluid fluid();

  Pose pose();

  double width();

  double height();

  Orientation orientation();

  /** Whether the body is riding another entity. */
  default boolean riding() {
    return false;
  }

  /** Whether the body is drawing a bow, which vanilla starts only with ammo to loose or in creative. */
  default boolean drawingBow() {
    return false;
  }

  /** The nearest wall the bounding box touches or would touch within {@code reach} blocks. */
  Optional<WallContact> wallContact(double reach);

  /** The nearest fluid face beside the body within {@code reach} blocks, such as a waterfall, as a wall to latch. */
  default Optional<WallContact> fluidWall(double reach) {
    double half = width() / 2.0D;
    double middle = height() / 2.0D;
    WallContact nearest = null;
    for (int side = 0; side < 4; side++) {
      double sx = side == 0 ? 1.0D : side == 1 ? -1.0D : 0.0D;
      double sz = side == 2 ? 1.0D : side == 3 ? -1.0D : 0.0D;
      for (double gap = 0.0D; gap <= reach; gap += 0.125D) {
        double out = half + gap + 0.01D;
        if (isFluid(blockAt(sx * out, middle, sz * out))) {
          if (nearest == null || gap < nearest.distance()) {
            nearest = new WallContact(new Vec3(0.0D - sx, 0.0D, 0.0D - sz), gap);
          }
          break;
        }
      }
    }
    return Optional.ofNullable(nearest);
  }

  private static boolean isFluid(Id block) {
    String path = block.toString();
    return path.equals("minecraft:water") || path.equals("minecraft:lava") || path.equals("minecraft:bubble_column");
  }

  /** The block at a local offset from the feet. */
  Id blockAt(double dx, double dy, double dz);

  /** Whether the bounding box moved by the local offset would collide. */
  boolean collides(double dx, double dy, double dz);

  /** The drop to the first floor below the feet, or a negative number when none lies within {@code maxDrop}. */
  double ledgeBelow(double maxDrop);
}

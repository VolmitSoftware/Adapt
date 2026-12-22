package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.motion.WallContact;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Latch faces that are not blocks, such as a golem's side, carried to the predicting client in the wall kernels'
 * tuning: up to {@link #MOST} boxes as {@code surface<i>x}, {@code y}, {@code z} (bottom centre), {@code w} (half width)
 * and {@code h} (height).
 */
public final class WallJumpKernel {
  public static final int MOST = 4;
  /** How far from the player a surface is sent, so a face stays known between tuning pulses. */
  static final double SEND_REACH = 6.0D;

  private WallJumpKernel() {
  }

  /** The tuning scalars for the first {@link #MOST} registered surfaces near the player. */
  public static Map<String, Double> scalars(PlayerRef player) {
    return scalars(AgilityWallLatch.surfacesNear(player, SEND_REACH));
  }

  /** The tuning scalars for {@code boxes}, past the first {@link #MOST} dropped. */
  public static Map<String, Double> scalars(List<Box> boxes) {
    Map<String, Double> scalars = new HashMap<>();
    for (int i = 0; i < Math.min(MOST, boxes.size()); i++) {
      Box box = boxes.get(i);
      scalars.put("surface" + i + "x", (box.minX() + box.maxX()) / 2.0D);
      scalars.put("surface" + i + "y", box.minY());
      scalars.put("surface" + i + "z", (box.minZ() + box.maxZ()) / 2.0D);
      scalars.put("surface" + i + "w", Math.max(box.maxX() - box.minX(), box.maxZ() - box.minZ()) / 2.0D);
      scalars.put("surface" + i + "h", box.maxY() - box.minY());
    }
    return scalars;
  }

  /** The nearest granted surface the body touches or would touch within {@code reach}, as a wall contact. */
  public static Optional<WallContact> surface(MotionBody body, MotionTuning tuning, double reach) {
    Vec3 feet = body.position();
    double half = body.width() / 2.0D;
    WallContact nearest = null;
    for (int i = 0; i < MOST; i++) {
      double w = tuning.scalar("surface" + i + "w", 0.0D);
      if (w <= 0.0D) {
        continue;
      }
      double x = tuning.scalar("surface" + i + "x", 0.0D);
      double y = tuning.scalar("surface" + i + "y", 0.0D);
      double z = tuning.scalar("surface" + i + "z", 0.0D);
      double h = tuning.scalar("surface" + i + "h", 0.0D);
      if (feet.y() + body.height() < y || feet.y() > y + h) {
        continue;
      }
      double dx = feet.x() - x;
      double dz = feet.z() - z;
      double gapX = Math.abs(dx) - w - half;
      double gapZ = Math.abs(dz) - w - half;
      double gap = Math.max(gapX, gapZ);
      if (gap > reach) {
        continue;
      }
      Vec3 normal = gapX >= gapZ ? new Vec3(Math.signum(dx), 0.0D, 0.0D) : new Vec3(0.0D, 0.0D, Math.signum(dz));
      if (normal.lengthSquared() < 1.0E-6D) {
        continue;
      }
      double distance = Math.max(0.0D, gap);
      if (nearest == null || distance < nearest.distance()) {
        nearest = new WallContact(normal, distance);
      }
    }
    return Optional.ofNullable(nearest);
  }
}

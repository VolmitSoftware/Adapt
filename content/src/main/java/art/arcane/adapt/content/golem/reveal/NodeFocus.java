package art.arcane.adapt.content.golem.reveal;

import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Which of the nodes a viewer can see shows its full label: the one they look at, else the nearest. The others keep
 * only their face icon, so labels of nodes set close together never stack. The current pick holds against a close
 * rival so the label does not flick between two nodes at the edge.
 */
final class NodeFocus {
  /** Cosine of the widest angle off the view line that still counts as looking at a node: about 12 degrees. */
  static final double LOOK = 0.978D;
  private static final double LOOK_HOLD = 0.004D;
  private static final double NEAR_HOLD = 1.1D;
  private static final double NEAR_SLACK = 0.25D;

  private NodeFocus() {
  }

  /** The focused key among {@code labels}, each at its label's position, for eyes at {@code eye} looking along {@code look}. */
  static <T> @Nullable T pick(Vec3 eye, Vec3 look, Map<T, Vec3> labels, @Nullable T current) {
    if (labels.isEmpty()) {
      return null;
    }
    Vec3 view = look.normalize();
    T looked = null;
    double lookedCos = LOOK;
    T nearest = null;
    double nearestDistance = Double.MAX_VALUE;
    for (Map.Entry<T, Vec3> entry : labels.entrySet()) {
      Vec3 toward = entry.getValue().subtract(eye);
      double distance = toward.length();
      double cos = distance < 1.0E-6D ? 1D : view.dot(toward.multiply(1D / distance));
      if (cos >= lookedCos) {
        looked = entry.getKey();
        lookedCos = cos;
      }
      if (distance < nearestDistance) {
        nearest = entry.getKey();
        nearestDistance = distance;
      }
    }
    Vec3 held = current == null ? null : labels.get(current);
    if (looked != null) {
      if (held != null && !current.equals(looked) && cos(eye, view, held) >= lookedCos - LOOK_HOLD) {
        return current;
      }
      return looked;
    }
    if (held != null && cos(eye, view, held) < LOOK && held.subtract(eye).length() <= (nearestDistance * NEAR_HOLD) + NEAR_SLACK) {
      return current;
    }
    return nearest;
  }

  private static double cos(Vec3 eye, Vec3 view, Vec3 at) {
    Vec3 toward = at.subtract(eye);
    double distance = toward.length();
    return distance < 1.0E-6D ? 1D : view.dot(toward.multiply(1D / distance));
  }
}

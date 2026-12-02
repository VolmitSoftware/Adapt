package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.item.ChalkWandItem.Mode;
import art.arcane.adapt.content.item.ChalkWandItem.Plan;
import art.arcane.adapt.content.item.ChalkWandItem.Point;

import java.util.List;
import java.util.Locale;

/** Distances and sizes the measuring tape and a finished chalk guide read out. */
final class ArchitectChalkMeasure {
  private ArchitectChalkMeasure() {
  }

  /** The straight distance between two block centers. */
  static double distance(Point first, Point second) {
    return Math.sqrt(ArchitectChalkGeometry.squaredDistance(first, second));
  }

  /** The blocks the box with these opposite corners spans along x, y and z, both corners included. */
  static int[] span(Point first, Point second) {
    return new int[]{
        Math.abs(first.x() - second.x()) + 1,
        Math.abs(first.y() - second.y()) + 1,
        Math.abs(first.z() - second.z()) + 1
    };
  }

  /** The blocks inside the box with these opposite corners, both corners included. */
  static long volume(Point first, Point second) {
    int[] span = span(first, second);
    return (long) span[0] * span[1] * span[2];
  }

  /** The length of a path through {@code points}, segment by segment. */
  static double pathLength(List<Point> points) {
    double length = 0D;
    for (int index = 1; index < points.size(); index++) {
      length += distance(points.get(index - 1), points.get(index));
    }
    return length;
  }

  /** The tape's read-out for two clicked blocks. */
  static Text tape(Point first, Point second) {
    int[] span = span(first, second);
    return Text.key("adapt.architect.chalk_line.measure")
        .with("distance", decimal(distance(first, second)))
        .with("dx", Math.abs(first.x() - second.x()))
        .with("dy", Math.abs(first.y() - second.y()))
        .with("dz", Math.abs(first.z() - second.z()))
        .with("size", span[0] + "x" + span[1] + "x" + span[2])
        .with("volume", volume(first, second));
  }

  /** The size of a finished guide: its length, a circle's or sphere's radius, a box's sides; null while unfinished. */
  static Text guide(Mode mode, Plan plan, double maxArcRadius) {
    if (plan == null || plan.isEmpty()) {
      return null;
    }
    List<Point> points = plan.points();
    if (points.size() < 2 || mode == Mode.ARC && points.size() < 3) {
      return null;
    }
    Point first = points.getFirst();
    Point second = points.get(1);
    return switch (mode) {
      case LINE -> length(distance(first, second));
      case POLYLINE -> length(pathLength(points));
      case ARC -> length(ArchitectChalkGeometry.arcLength(first, second, points.get(2), maxArcRadius));
      case CIRCLE -> radius(ArchitectChalkGeometry.circleRadius(first, second, plan.plane()));
      case SPHERE -> radius(ArchitectChalkGeometry.sphereRadius(first, second));
      case CUBE -> {
        int[] span = span(first, second);
        yield Text.key("adapt.architect.chalk_line.size").with("size", span[0] + "x" + span[1] + "x" + span[2])
            .with("volume", volume(first, second));
      }
    };
  }

  static String decimal(double value) {
    return String.format(Locale.ROOT, "%.1f", value);
  }

  private static Text length(double blocks) {
    return Text.key("adapt.architect.chalk_line.length").with("length", decimal(blocks));
  }

  private static Text radius(long blocks) {
    return Text.key("adapt.architect.chalk_line.radius").with("radius", blocks);
  }
}

package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.content.item.ChalkWandItem.Mode;
import art.arcane.adapt.content.item.ChalkWandItem.Plan;
import art.arcane.adapt.content.item.ChalkWandItem.Plane;
import art.arcane.adapt.content.item.ChalkWandItem.Point;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The blocks a chalk fill lays along a finished guide, and the ordered path a template repeat walks. */
public final class ArchitectChalkFill {
  private ArchitectChalkFill() {
  }

  public enum Shape { OUTLINE, DISC, WALL }

  /**
   * The finished guide as one ordered path: lines and polylines from start to end, arcs from start through to end,
   * circles once round by angle without their center, a sphere's equator, and the floor rectangle of a box. Empty while
   * the guide is unfinished.
   */
  public static List<Point> path(Mode mode, Plan plan, double maxArcRadius) {
    if (plan == null || plan.isEmpty()) {
      return List.of();
    }
    List<Point> points = plan.points();
    return switch (mode) {
      case LINE -> points.size() == 2 ? ArchitectChalkGeometry.line(points.getFirst(), points.get(1)) : List.of();
      case POLYLINE -> points.size() >= 2 ? ArchitectChalkGeometry.polyline(points) : List.of();
      case CIRCLE -> points.size() == 2 ? aroundCenter(points.getFirst(), plan.plane(),
          ArchitectChalkGeometry.circle(points.getFirst(), points.get(1), plan.plane())) : List.of();
      case ARC -> points.size() == 3
          ? ArchitectChalkGeometry.arc(points.getFirst(), points.get(1), points.get(2), maxArcRadius) : List.of();
      case SPHERE -> points.size() == 2 ? aroundCenter(points.getFirst(), Plane.XZ, ArchitectChalkGeometry.circle(
          points.getFirst(), ArchitectChalkGeometry.sphereRadius(points.getFirst(), points.get(1)), Plane.XZ))
          : List.of();
      case CUBE -> points.size() == 2 ? footprint(points.getFirst(), points.get(1)) : List.of();
    };
  }

  /**
   * The path widened to a road {@code width} blocks across: each cell plus the cells to its left and right of the
   * horizontal direction of travel through it, on the cell's own height, so a road follows hills and turns. Widths of
   * 1 or less give the path back; an even width leans right.
   */
  public static List<Point> widen(List<Point> path, int width) {
    if (width <= 1 || path.isEmpty()) {
      return List.copyOf(path);
    }
    int left = (width - 1) / 2;
    int right = width - 1 - left;
    Set<Point> road = new LinkedHashSet<>();
    for (int index = 0; index < path.size(); index++) {
      Point cell = path.get(index);
      Point before = path.get(Math.max(0, index - 1));
      Point after = path.get(Math.min(path.size() - 1, index + 1));
      int dx = Integer.signum(after.x() - before.x());
      int dz = Integer.signum(after.z() - before.z());
      if (dx == 0 && dz == 0) {
        dx = 1;
      }
      int nx = -dz;
      int nz = dx;
      road.add(cell);
      boolean diagonal = nx != 0 && nz != 0;
      for (int step = 1; step <= Math.max(left, right); step++) {
        for (int side : new int[]{step <= left ? 1 : 0, step <= right ? -1 : 0}) {
          if (side == 0) {
            continue;
          }
          int ox = nx * step * side;
          int oz = nz * step * side;
          road.add(new Point(cell.x() + ox, cell.y(), cell.z() + oz));
          if (diagonal) {
            // diagonal offsets alone leave a checkerboard; the two orthogonal neighbours close it
            road.add(new Point(cell.x() + ox, cell.y(), cell.z() + oz - (nz * side)));
            road.add(new Point(cell.x() + ox - (nx * side), cell.y(), cell.z() + oz));
          }
        }
      }
    }
    return List.copyOf(road);
  }

  /**
   * The blocks to lay, in build order. An outline follows the path, or the shell of a sphere and the edges of a box; a
   * disc fills a circle out from its center, and a sphere or box solid from the bottom up; a wall stacks the outline
   * {@code height} layers along the guide plane's normal, upwards for flat guides and towards {@code towards} (+1 or
   * -1) for upright circles, makes a sphere's upper half and a box's four sides.
   */
  public static List<Point> fill(Mode mode, Plan plan, Shape shape, int height, int towards, double maxArcRadius) {
    if (plan != null && plan.points().size() == 2 && (mode == Mode.SPHERE || mode == Mode.CUBE)) {
      Point first = plan.points().getFirst();
      Point second = plan.points().get(1);
      return mode == Mode.SPHERE ? sphere(first, second, shape) : box(first, second, shape, height);
    }
    List<Point> base = shape == Shape.DISC && mode == Mode.CIRCLE && plan != null && plan.points().size() == 2
        ? disc(plan.points().getFirst(), plan.points().get(1), plan.plane())
        : path(mode, plan, maxArcRadius);
    if (shape != Shape.WALL || height <= 1 || base.isEmpty()) {
      return base;
    }
    Plane plane = mode == Mode.CIRCLE ? plan.plane() : Plane.XZ;
    int step = plane == Plane.XZ ? 1 : (towards < 0 ? -1 : 1);
    return stack(base, plane, height, step);
  }

  /** Every block of the circle's plane within its radius, nearest the center first. */
  static List<Point> disc(Point center, Point radiusPoint, Plane plane) {
    List<Point> ring = ArchitectChalkGeometry.circle(center, radiusPoint, plane);
    if (ring.isEmpty()) {
      return List.of();
    }
    double radius = 0D;
    for (Point point : ring) {
      radius = Math.max(radius, Math.sqrt(ArchitectChalkGeometry.squaredDistance(center, point)));
    }
    int reach = (int) Math.ceil(radius);
    double limit = (radius + 0.5D) * (radius + 0.5D);
    List<Point> disc = new ArrayList<>();
    for (int u = -reach; u <= reach; u++) {
      for (int v = -reach; v <= reach; v++) {
        if ((u * u) + (v * v) <= limit) {
          disc.add(inPlane(center, plane, u, v));
        }
      }
    }
    disc.sort(Comparator.comparingDouble((Point point) -> ArchitectChalkGeometry.squaredDistance(center, point)));
    return List.copyOf(disc);
  }

  /**
   * A sphere from the bottom up: its one-block shell for an outline, every block inside for a disc, and the shell's
   * upper half, a dome, for a wall.
   */
  static List<Point> sphere(Point center, Point radiusPoint, Shape shape) {
    int radius = ArchitectChalkGeometry.sphereRadius(center, radiusPoint);
    if (radius <= 0) {
      return List.of();
    }
    double limit = (radius + 0.5D) * (radius + 0.5D);
    List<Point> blocks = new ArrayList<>();
    for (int dy = shape == Shape.WALL ? 0 : -radius; dy <= radius; dy++) {
      for (int dx = -radius; dx <= radius; dx++) {
        for (int dz = -radius; dz <= radius; dz++) {
          if (!inside(dx, dy, dz, limit)) {
            continue;
          }
          if (shape == Shape.DISC || !inside(dx + 1, dy, dz, limit) || !inside(dx - 1, dy, dz, limit)
              || !inside(dx, dy + 1, dz, limit) || !inside(dx, dy - 1, dz, limit)
              || !inside(dx, dy, dz + 1, limit) || !inside(dx, dy, dz - 1, limit)) {
            blocks.add(new Point(center.x() + dx, center.y() + dy, center.z() + dz));
          }
        }
      }
    }
    return List.copyOf(blocks);
  }

  /**
   * A box from the bottom up: its twelve edges for an outline, every block inside for a disc, and its four sides for a
   * wall; a flat box's sides rise {@code height} layers.
   */
  static List<Point> box(Point first, Point second, Shape shape, int height) {
    if (shape == Shape.OUTLINE) {
      List<Point> edges = new ArrayList<>(ArchitectChalkGeometry.boxEdges(first, second));
      edges.sort(Comparator.comparingInt(Point::y));
      return List.copyOf(edges);
    }
    int minX = Math.min(first.x(), second.x());
    int minY = Math.min(first.y(), second.y());
    int minZ = Math.min(first.z(), second.z());
    int maxX = Math.max(first.x(), second.x());
    int maxY = Math.max(first.y(), second.y());
    int maxZ = Math.max(first.z(), second.z());
    if (shape == Shape.WALL && minY == maxY) {
      return stack(footprint(first, second), Plane.XZ, Math.max(1, height), 1);
    }
    List<Point> blocks = new ArrayList<>();
    for (int y = minY; y <= maxY; y++) {
      for (int x = minX; x <= maxX; x++) {
        for (int z = minZ; z <= maxZ; z++) {
          if (shape == Shape.DISC || x == minX || x == maxX || z == minZ || z == maxZ) {
            blocks.add(new Point(x, y, z));
          }
        }
      }
    }
    return List.copyOf(blocks);
  }

  /** The rectangle a box stands on, once round from its lowest corner, at the lower corner's height. */
  static List<Point> footprint(Point first, Point second) {
    int y = Math.min(first.y(), second.y());
    int minX = Math.min(first.x(), second.x());
    int minZ = Math.min(first.z(), second.z());
    int maxX = Math.max(first.x(), second.x());
    int maxZ = Math.max(first.z(), second.z());
    return ArchitectChalkGeometry.polyline(List.of(new Point(minX, y, minZ), new Point(maxX, y, minZ),
        new Point(maxX, y, maxZ), new Point(minX, y, maxZ), new Point(minX, y, minZ)));
  }

  private static List<Point> stack(List<Point> base, Plane plane, int height, int step) {
    Set<Point> layers = new LinkedHashSet<>(base.size() * height);
    for (int layer = 0; layer < height; layer++) {
      int offset = layer * step;
      for (Point point : base) {
        layers.add(switch (plane) {
          case XZ -> new Point(point.x(), point.y() + offset, point.z());
          case XY -> new Point(point.x(), point.y(), point.z() + offset);
          case YZ -> new Point(point.x() + offset, point.y(), point.z());
        });
      }
    }
    return List.copyOf(layers);
  }

  private static boolean inside(int dx, int dy, int dz, double limit) {
    return (dx * dx) + (dy * dy) + (dz * dz) <= limit;
  }

  private static List<Point> aroundCenter(Point center, Plane plane, List<Point> ring) {
    List<Point> ordered = new ArrayList<>(ring);
    ordered.sort(Comparator.comparingDouble((Point point) -> angle(center, plane, point)));
    return List.copyOf(ordered);
  }

  private static double angle(Point center, Plane plane, Point point) {
    return switch (plane) {
      case XZ -> Math.atan2(point.z() - center.z(), point.x() - center.x());
      case XY -> Math.atan2(point.y() - center.y(), point.x() - center.x());
      case YZ -> Math.atan2(point.z() - center.z(), point.y() - center.y());
    };
  }

  private static Point inPlane(Point center, Plane plane, int u, int v) {
    return switch (plane) {
      case XZ -> new Point(center.x() + u, center.y(), center.z() + v);
      case XY -> new Point(center.x() + u, center.y() + v, center.z());
      case YZ -> new Point(center.x(), center.y() + u, center.z() + v);
    };
  }
}

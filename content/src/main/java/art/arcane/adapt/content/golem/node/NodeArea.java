package art.arcane.adapt.content.golem.node;

import art.arcane.adapt.content.golem.GolemGroupPerks;
import art.arcane.adapt.content.golem.NodeType;

public final class NodeArea {
  private NodeArea() {
  }

  public static int[] center(NodeKey key) {
    return new int[]{key.x() + key.face().dx(), key.y() + key.face().dy(), key.z() + key.face().dz()};
  }

  /**
   * The area the node works: its stored area, widened on each axis by Wide Fields for a gathering node whose owner has
   * the perk.
   */
  public static NodeCuboid area(NodeRecord record) {
    NodeCuboid stored = record.area();
    if (!gathering(record.type()) || !GolemGroupPerks.active(record.owner(), GolemGroupPerks.GATHERING)) {
      return stored;
    }
    return widened(stored, GolemGroupPerks.settings().fieldScale());
  }

  /** {@code area} with every face pushed out from the node by {@code scale}, so each axis grows about that many times. */
  public static NodeCuboid widened(NodeCuboid area, double scale) {
    if (scale <= 1D) {
      return area;
    }
    return new NodeCuboid((int) Math.floor(area.minX() * scale), (int) Math.floor(area.minY() * scale), (int) Math.floor(area.minZ() * scale),
        (int) Math.ceil(area.maxX() * scale), (int) Math.ceil(area.maxY() * scale), (int) Math.ceil(area.maxZ() * scale));
  }

  /** The farthest horizontal reach the node's area can have, Wide Fields included whether or not its owner is online. */
  public static int maxHorizontalReach(NodeRecord record) {
    NodeCuboid stored = record.area();
    return gathering(record.type()) ? widened(stored, GolemGroupPerks.settings().fieldScale()).horizontalReach() : stored.horizontalReach();
  }

  public static boolean gathering(NodeType type) {
    return switch (type) {
      case HARVEST, LUMBER, BREAKER, PASTURE, FISHING -> true;
      default -> false;
    };
  }

  public static boolean covers(NodeKey key, NodeRecord record, double x, double y, double z) {
    return covers(key, area(record), x, y, z);
  }

  public static boolean covers(NodeKey key, NodeCuboid area, double x, double y, double z) {
    int[] center = center(key);
    return area.contains(block(x) - center[0], block(y) - center[1], block(z) - center[2]);
  }

  public static int volume(NodeRecord record) {
    return area(record).volume();
  }

  public static boolean inWorld(NodeKey key, NodeCuboid area, int minimumHeight, int maximumHeight) {
    int centerY = key.y() + key.face().dy();
    return (long) centerY + area.minY() >= minimumHeight && (long) centerY + area.maxY() < maximumHeight;
  }

  public static int[] position(NodeKey key, NodeRecord record, int index) {
    return position(key, area(record), index);
  }

  public static int[] position(NodeKey key, NodeCuboid area, int index) {
    int spanX = area.spanX();
    int spanZ = area.spanZ();
    int offsetX = index % spanX;
    int offsetZ = (index / spanX) % spanZ;
    int offsetY = index / (spanX * spanZ);
    int[] center = center(key);
    return new int[]{center[0] + area.minX() + offsetX, center[1] + area.minY() + offsetY, center[2] + area.minZ() + offsetZ};
  }

  private static int block(double coordinate) {
    return (int) Math.floor(coordinate);
  }
}

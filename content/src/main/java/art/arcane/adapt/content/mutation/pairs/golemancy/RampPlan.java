package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * A Siege Ladder route: a bounded A* over the cells a golem can stand in, stepping one block up, level or down per
 * block, from its feet to an open cell beside its target. A stand cell needs three open cells for the golem's body;
 * a stand cell with nothing solid under it costs one placed block. The route keeps the placed blocks under the cap and
 * the climb within the rise limit.
 */
record RampPlan(List<BlockRef> supports, BlockRef stand) {
  private static final int BODY = 3;
  private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
  private static final int MARGIN = 3;

  /** The route, or null when none fits the limits. */
  static @Nullable RampPlan plan(WorldRef world, int fromX, int fromY, int fromZ, int toX, int toY, int toZ,
                                 int maxRise, int maxGap, int blockCap, int maxSearch) {
    int minX = Math.min(fromX, toX) - MARGIN;
    int maxX = Math.max(fromX, toX) + MARGIN;
    int minZ = Math.min(fromZ, toZ) - MARGIN;
    int maxZ = Math.max(fromZ, toZ) + MARGIN;
    if (maxX - minX > maxGap + (2 * MARGIN) + maxRise || maxZ - minZ > maxGap + (2 * MARGIN) + maxRise
        || toY - fromY > maxRise) {
      return null;
    }
    int lowY = Math.min(fromY, toY) - 1;
    int highY = Math.max(fromY, toY);
    Map<Long, Node> seen = new HashMap<>();
    PriorityQueue<Node> open = new PriorityQueue<>((Node a, Node b) -> Integer.compare(a.score, b.score));
    Node start = new Node(fromX, fromY, fromZ, null, 0, 0, false);
    start.score = heuristic(start, toX, toY, toZ);
    open.add(start);
    seen.put(key(fromX, fromY, fromZ), start);
    int searched = 0;
    while (!open.isEmpty() && searched++ < maxSearch) {
      Node node = open.poll();
      if (node.y == toY && Math.abs(node.x - toX) + Math.abs(node.z - toZ) == 1) {
        return route(world, node);
      }
      for (int[] side : SIDES) {
        for (int dy = -1; dy <= 1; dy++) {
          int x = node.x + side[0];
          int y = node.y + dy;
          int z = node.z + side[1];
          if (x < minX || x > maxX || z < minZ || z > maxZ || y < lowY || y > highY || y - fromY > maxRise) {
            continue;
          }
          if (!clear(world, x, y, z) || (dy > 0 && !open(world.blockAt(node.x, node.y + BODY, node.z)))) {
            continue;
          }
          boolean placed = !standable(world.blockAt(x, y - 1, z));
          int blocks = node.blocks + (placed ? 1 : 0);
          if (blocks > blockCap || (placed && crosses(node, x, y - 1, z))) {
            continue;
          }
          int cost = node.cost + 1 + (placed ? 1 : 0);
          long key = key(x, y, z);
          Node known = seen.get(key);
          if (known != null && known.cost <= cost) {
            continue;
          }
          Node next = new Node(x, y, z, node, cost, blocks, placed);
          next.score = cost + heuristic(next, toX, toY, toZ);
          seen.put(key, next);
          open.add(next);
        }
      }
    }
    return null;
  }

  private static RampPlan route(WorldRef world, Node end) {
    List<BlockRef> supports = new ArrayList<>();
    for (Node node = end; node != null; node = node.parent) {
      if (node.placed) {
        supports.add(world.blockAt(node.x, node.y - 1, node.z));
      }
    }
    Collections.reverse(supports);
    return new RampPlan(List.copyOf(supports), world.blockAt(end.x, end.y, end.z));
  }

  /** Whether a block at x, y, z would stand in the body of a cell the route already passed. */
  private static boolean crosses(Node from, int x, int y, int z) {
    for (Node node = from; node != null; node = node.parent) {
      if (node.x == x && node.z == z && y >= node.y && y < node.y + BODY) {
        return true;
      }
    }
    return false;
  }

  private static boolean clear(WorldRef world, int x, int y, int z) {
    for (int up = 0; up < BODY; up++) {
      if (!open(world.blockAt(x, y + up, z))) {
        return false;
      }
    }
    return true;
  }

  private static boolean open(BlockRef block) {
    return (block.isAir() || block.isReplaceable()) && !block.isLiquid();
  }

  private static boolean standable(BlockRef block) {
    return block.isSolid() && !block.isPassable();
  }

  private static int heuristic(Node node, int toX, int toY, int toZ) {
    return Math.abs(node.x - toX) + Math.abs(node.y - toY) + Math.abs(node.z - toZ);
  }

  private static long key(int x, int y, int z) {
    return ((long) x & 0x3FFFFFFL) | (((long) z & 0x3FFFFFFL) << 26) | (((long) y & 0xFFFL) << 52);
  }

  private static final class Node {
    final int x;
    final int y;
    final int z;
    final @Nullable Node parent;
    final int cost;
    final int blocks;
    final boolean placed;
    int score;

    Node(int x, int y, int z, @Nullable Node parent, int cost, int blocks, boolean placed) {
      this.x = x;
      this.y = y;
      this.z = z;
      this.parent = parent;
      this.cost = cost;
      this.blocks = blocks;
      this.placed = placed;
    }
  }
}

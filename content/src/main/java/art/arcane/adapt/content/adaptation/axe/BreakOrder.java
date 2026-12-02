package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.platform.value.BlockPos;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** The orders staged breaks run in, as pure functions of block positions. */
public final class BreakOrder {
  private BreakOrder() {
  }

  /** Lowest first, nearest the origin's column first within a layer: a trunk cracking from the cut upward. */
  public static <T> List<T> bottomUp(Collection<T> blocks, Function<T, BlockPos> position, BlockPos origin) {
    List<T> ordered = new ArrayList<>(blocks);
    ordered.sort(Comparator.comparingInt((T block) -> position.apply(block).y())
        .thenComparingInt((T block) -> horizontal(position.apply(block), origin)));
    return ordered;
  }

  /** Nearest the origin first: rings spreading out from the struck block. */
  public static <T> List<T> outward(Collection<T> blocks, Function<T, BlockPos> position, BlockPos origin) {
    List<T> ordered = new ArrayList<>(blocks);
    ordered.sort(Comparator.comparingInt((T block) -> distanceSquared(position.apply(block), origin))
        .thenComparingInt((T block) -> -position.apply(block).y()));
    return ordered;
  }

  /**
   * Breadth-first through touching blocks from the origin, so a vein breaks along its own shape. Blocks no chain
   * reaches follow, nearest first.
   */
  public static <T> List<T> connected(Collection<T> blocks, Function<T, BlockPos> position, BlockPos origin) {
    Map<BlockPos, T> byPosition = new HashMap<>();
    for (T block : blocks) {
      byPosition.put(position.apply(block), block);
    }
    Set<BlockPos> seen = new LinkedHashSet<>();
    Deque<BlockPos> queue = new ArrayDeque<>();
    queue.add(origin);
    if (byPosition.containsKey(origin)) {
      seen.add(origin);
    }
    while (!queue.isEmpty()) {
      BlockPos current = queue.poll();
      for (int dx = -1; dx <= 1; dx++) {
        for (int dy = -1; dy <= 1; dy++) {
          for (int dz = -1; dz <= 1; dz++) {
            BlockPos next = new BlockPos(current.x() + dx, current.y() + dy, current.z() + dz);
            if (byPosition.containsKey(next) && seen.add(next)) {
              queue.add(next);
            }
          }
        }
      }
    }
    List<T> ordered = new ArrayList<>(blocks.size());
    for (BlockPos found : seen) {
      ordered.add(byPosition.get(found));
    }
    List<T> rest = new ArrayList<>();
    for (T block : blocks) {
      if (!seen.contains(position.apply(block))) {
        rest.add(block);
      }
    }
    ordered.addAll(outward(rest, position, origin));
    return ordered;
  }

  /** Ring by ring around the origin, each ring swept by angle: a bore face opening in a spiral. */
  public static <T> List<T> spiral(Collection<T> blocks, Function<T, BlockPos> position, BlockPos origin) {
    boolean flatX = true;
    boolean flatY = true;
    for (T block : blocks) {
      BlockPos at = position.apply(block);
      flatX &= at.x() == origin.x();
      flatY &= at.y() == origin.y();
    }
    boolean useX = !flatX;
    boolean useY = !flatY;
    List<T> ordered = new ArrayList<>(blocks);
    ordered.sort(Comparator.comparingInt((T block) -> ring(position.apply(block), origin))
        .thenComparingDouble((T block) -> angle(position.apply(block), origin, useX, useY)));
    return ordered;
  }

  /** Blocks to start each tick so {@code count} blocks finish in about {@code ticks}. */
  public static int pace(int count, int ticks) {
    return Math.max(1, (count + Math.max(1, ticks) - 1) / Math.max(1, ticks));
  }

  private static int ring(BlockPos at, BlockPos origin) {
    return Math.max(Math.abs(at.x() - origin.x()), Math.max(Math.abs(at.y() - origin.y()), Math.abs(at.z() - origin.z())));
  }

  private static double angle(BlockPos at, BlockPos origin, boolean useX, boolean useY) {
    double first = useX ? at.x() - origin.x() : at.z() - origin.z();
    double second = useY ? at.y() - origin.y() : at.z() - origin.z();
    double theta = Math.atan2(second, first);
    return theta < 0D ? theta + Math.PI * 2D : theta;
  }

  private static int horizontal(BlockPos at, BlockPos origin) {
    int dx = at.x() - origin.x();
    int dz = at.z() - origin.z();
    return dx * dx + dz * dz;
  }

  private static int distanceSquared(BlockPos at, BlockPos origin) {
    int dx = at.x() - origin.x();
    int dy = at.y() - origin.y();
    int dz = at.z() - origin.z();
    return dx * dx + dy * dy + dz * dz;
  }
}

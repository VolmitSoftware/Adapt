package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The free-standing natural rock column a cut at its foot would topple: found layer by layer from the foot up. */
record PillarColumn(List<BlockRef> cells, int layers, int width) {
  /** Pointed dripstone and its block count as column rock beside everything a pickaxe mines. */
  static final Set<Id> ROCK = rock();

  private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

  private static Set<Id> rock() {
    Set<Id> rock = new HashSet<>(PickaxeSignals.NATURAL_ROCK);
    rock.add(Id.minecraft("pointed_dripstone"));
    rock.add(Id.minecraft("dripstone_block"));
    return Set.copyOf(rock);
  }

  /** One level of the column: its cells, and whether it is wider than allowed or holds anything but natural rock. */
  private record Slice(List<BlockRef> cells, boolean wide, boolean foreign) {
  }

  /**
   * The column rising from {@code foot}, or null when it does not qualify: at most {@code maxWidth} across, at least
   * {@code minHeight} layers, open to air or water on all four sides along at least half its height, nothing but
   * natural rock, and the block under the foot not part of the same column. The scan stops below the first layer wider
   * than {@code maxWidth} (a ceiling joint) and at {@code maxBlocks} blocks.
   */
  static @Nullable PillarColumn scan(BlockRef foot, int maxBlocks, int minHeight, int maxWidth) {
    if (!ROCK.contains(foot.type()) || Mutations.farmed(foot) || !isFoot(foot, maxWidth)) {
      return null;
    }
    List<BlockRef> cells = new ArrayList<>();
    List<BlockRef> seeds = List.of(foot);
    int layers = 0;
    int open = 0;
    int width = 1;
    while (!seeds.isEmpty() && cells.size() < maxBlocks) {
      Slice slice = slice(seeds, maxWidth);
      if (slice.wide() || cells.size() + slice.cells().size() > maxBlocks) {
        break;
      }
      if (slice.foreign()) {
        return null;
      }
      for (BlockRef cell : slice.cells()) {
        if (Mutations.farmed(cell)) {
          return null;
        }
      }
      cells.addAll(slice.cells());
      layers++;
      width = Math.max(width, extent(slice.cells()));
      if (opens(slice.cells())) {
        open++;
      }
      List<BlockRef> above = new ArrayList<>();
      for (BlockRef cell : slice.cells()) {
        BlockRef up = cell.relative(0, 1, 0);
        if (up.isSolid() && !up.isLiquid()) {
          above.add(up);
        }
      }
      seeds = above;
    }
    if (layers < minHeight || open * 2 < layers) {
      return null;
    }
    return new PillarColumn(List.copyOf(cells), layers, width);
  }

  /** The block under the foot is not rock of a column this narrow: it is the floor the pillar stands on. */
  private static boolean isFoot(BlockRef foot, int maxWidth) {
    BlockRef below = foot.relative(0, -1, 0);
    if (!below.isSolid() || below.isLiquid()) {
      return true;
    }
    Slice slice = slice(List.of(below), maxWidth);
    return slice.wide();
  }

  private static Slice slice(List<BlockRef> seeds, int maxWidth) {
    Set<Long> seen = new HashSet<>();
    List<BlockRef> cells = new ArrayList<>();
    Deque<BlockRef> queue = new ArrayDeque<>();
    for (BlockRef seed : seeds) {
      if (seen.add(seed.pos().asLong())) {
        queue.add(seed);
      }
    }
    boolean foreign = false;
    while (!queue.isEmpty()) {
      BlockRef cell = queue.poll();
      cells.add(cell);
      foreign |= !ROCK.contains(cell.type());
      if (cells.size() > maxWidth * maxWidth || extent(cells) > maxWidth) {
        return new Slice(cells, true, foreign);
      }
      for (int[] side : SIDES) {
        BlockRef next = cell.relative(side[0], 0, side[1]);
        if (next.isSolid() && !next.isLiquid() && seen.add(next.pos().asLong())) {
          queue.add(next);
        }
      }
    }
    return new Slice(cells, false, foreign);
  }

  private static int extent(List<BlockRef> cells) {
    int minX = Integer.MAX_VALUE;
    int maxX = Integer.MIN_VALUE;
    int minZ = Integer.MAX_VALUE;
    int maxZ = Integer.MIN_VALUE;
    for (BlockRef cell : cells) {
      minX = Math.min(minX, cell.x());
      maxX = Math.max(maxX, cell.x());
      minZ = Math.min(minZ, cell.z());
      maxZ = Math.max(maxZ, cell.z());
    }
    return Math.max(maxX - minX, maxZ - minZ) + 1;
  }

  /** Every block beside the layer's cells is air or water. */
  private static boolean opens(List<BlockRef> layer) {
    Set<Long> own = new HashSet<>();
    for (BlockRef cell : layer) {
      own.add(cell.pos().asLong());
    }
    for (BlockRef cell : layer) {
      for (int[] side : SIDES) {
        BlockRef next = cell.relative(side[0], 0, side[1]);
        if (!own.contains(next.pos().asLong()) && next.isSolid() && !next.isLiquid()) {
          return false;
        }
      }
    }
    return true;
  }
}

package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.platform.world.BlockRef;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Cells a death save filled for a moment and will put back, so mining one before then drops nothing. */
final class StandingCells {
  private final Set<Cell> cells = ConcurrentHashMap.newKeySet();

  void add(BlockRef block) {
    cells.add(Cell.of(block));
  }

  void remove(BlockRef block) {
    cells.remove(Cell.of(block));
  }

  boolean contains(BlockRef block) {
    return cells.contains(Cell.of(block));
  }

  private record Cell(UUID world, int x, int y, int z) {
    static Cell of(BlockRef block) {
      return new Cell(block.world().uid(), block.x(), block.y(), block.z());
    }
  }
}

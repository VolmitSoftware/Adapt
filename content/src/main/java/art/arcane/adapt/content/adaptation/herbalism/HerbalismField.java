package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockProbe;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Compost Cascade's field sweep: every block in a sphere, up to a block budget, skipping regions this thread does not own. */
public final class HerbalismField {
  private HerbalismField() {
  }

  public static int workFor(int candidates, int limit) {
    return Math.min(Math.max(0, candidates), Math.max(0, limit));
  }

  public static void scan(WorldRef world, Loc center, double radius, int blockBudget, Consumer<BlockRef> visit) {
    scanUntil(world, center, radius, blockBudget, () -> false, visit);
  }

  static void scanUntil(WorldRef world, Loc center, double radius, int blockBudget, BooleanSupplier done,
                        Consumer<BlockRef> visit) {
    sweep(world, center, radius, blockBudget, null, done, (BlockRef block) -> {
      visit.accept(block);
      return true;
    });
  }

  /**
   * Visits the sphere in x, y, z order, leaving out blocks {@code probe} rules out; without one it visits them all.
   * Every position counts toward the budget, visited or not, so the probe never changes how far the sweep reaches.
   * Returns the number of blocks visited.
   */
  static int sweep(WorldRef world, Loc center, double radius, int blockBudget, @Nullable BlockProbe probe,
                   BooleanSupplier done, Visit visit) {
    if (!Double.isFinite(radius) || radius < 0 || blockBudget <= 0) {
      return 0;
    }
    int r = (int) Math.floor(radius);
    double span = 2D * r + 1;
    int budget = workFor((int) (span * span * span), blockBudget);
    double rs = radius * radius;
    int cx = center.blockX();
    int cy = center.blockY();
    int cz = center.blockZ();
    if (r >= Integer.MAX_VALUE - Math.max(Math.abs((long) cx), Math.abs((long) cz))) {
      return 0;
    }
    int minY = world.minHeight();
    int maxY = world.maxHeight();
    FieldSections sections = new FieldSections(world, probe, (int) Math.max(minY, (long) cy - r),
        (int) Math.min(maxY - 1L, (long) cy + r), (cz - r) >> 4, (cz + r) >> 4);

    int visited = 0;
    for (int x = -r; x <= r; x++) {
      int blockX = cx + x;
      double yzSquared = rs - (double) x * x;
      int reachY = (int) Math.sqrt(yzSquared);
      for (int y = -reachY; y <= reachY; y++) {
        if (budget <= 0 || done.getAsBoolean()) {
          return visited;
        }
        int blockY = cy + y;
        int reachZ = (int) Math.sqrt(yzSquared - (double) y * y);
        int row = (int) Math.min(budget, 2L * reachZ + 1);
        budget -= row;
        if (blockY < minY || blockY >= maxY) {
          continue;
        }
        int z = cz - reachZ;
        int end = z + row;
        while (z < end) {
          int next = Math.min(end, (z | 15) + 1);
          FieldSections.Answer answer = sections.at(blockX >> 4, blockY >> 4, z >> 4);
          if (answer.skipped()) {
            z = next;
            continue;
          }
          for (; z < next; z++) {
            if (answer == FieldSections.Answer.TEST && !sections.matches(blockX, blockY, z)) {
              continue;
            }
            if (done.getAsBoolean()) {
              return visited;
            }
            visited++;
            if (visit.at(world.blockAt(blockX, blockY, z))) {
              sections.changed();
            }
          }
        }
      }
    }
    return visited;
  }

  @FunctionalInterface
  interface Visit {
    /** Returns whether other code ran that may have changed blocks the sweep has yet to reach. */
    boolean at(BlockRef block);
  }
}

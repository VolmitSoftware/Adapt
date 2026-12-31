package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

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

  /** Walk the same x/y/z order as a cube filtered to the sphere, including skipped positions in the budget. */
  static void scanUntil(WorldRef world, Loc center, double radius, int blockBudget, BooleanSupplier done,
                        Consumer<BlockRef> visit) {
    if (!Double.isFinite(radius) || radius < 0 || blockBudget <= 0) {
      return;
    }
    int r = (int) Math.floor(radius);
    double span = 2D * r + 1;
    int budget = workFor((int) (span * span * span), blockBudget);
    double rs = radius * radius;
    int cx = center.blockX();
    int cy = center.blockY();
    int cz = center.blockZ();
    if (r >= Integer.MAX_VALUE - Math.max(Math.abs((long) cx), Math.abs((long) cz))) {
      return;
    }
    int minY = world.minHeight();
    int maxY = world.maxHeight();
    AdaptScheduler scheduler = AdaptApi.scheduler();
    boolean regionized = scheduler.isRegionized();

    // One ownership/load check per chunk for normal fields. Large configured radii must not allocate by volume.
    int firstChunkZ = (cz - r) >> 4;
    int lastChunkZ = (cz + r) >> 4;
    boolean[] readable = new boolean[Math.min(64, lastChunkZ - firstChunkZ + 1)];
    int previousChunkX = Integer.MIN_VALUE;
    for (int x = -r; x <= r; x++) {
      int blockX = cx + x;
      int chunkX = blockX >> 4;
      if (chunkX != previousChunkX) {
        for (int i = 0; i < readable.length; i++) {
          int chunkZ = firstChunkZ + i;
          readable[i] = (!regionized || scheduler.owns(world, chunkX, chunkZ)) && world.isChunkLoaded(chunkX, chunkZ);
        }
        previousChunkX = chunkX;
      }
      double yzSquared = rs - (double) x * x;
      int reachY = (int) Math.sqrt(yzSquared);
      for (int y = -reachY; y <= reachY; y++) {
        int blockY = cy + y;
        int reachZ = (int) Math.sqrt(yzSquared - (double) y * y);
        for (int z = -reachZ; z <= reachZ; z++) {
          if (budget-- <= 0 || done.getAsBoolean()) {
            return;
          }
          if (blockY < minY || blockY >= maxY) {
            continue;
          }
          int blockZ = cz + z;
          int chunkZ = blockZ >> 4;
          int index = chunkZ - firstChunkZ;
          if (index < readable.length ? readable[index]
              : (!regionized || scheduler.owns(world, chunkX, chunkZ)) && world.isChunkLoaded(chunkX, chunkZ)) {
            visit.accept(world.blockAt(blockX, blockY, blockZ));
          }
        }
      }
    }
  }
}

package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/** Keen Eye's container search without its view cone or line of sight, for abilities that see through walls. */
public final class KeenEyeFinds {
  private KeenEyeFinds() {
  }

  /**
   * Block entities accepted by {@code accepts} within {@code reach} of {@code center} in loaded chunks this thread
   * owns, nearest first, at most {@code limit}.
   */
  public static List<BlockRef> around(Loc center, double reach, int limit, Predicate<Id> accepts) {
    WorldRef world = center.world();
    List<BlockRef> found = new ArrayList<>();
    if (world == null || limit <= 0) {
      return found;
    }
    double reachSquared = reach * reach;
    int chunkRadius = Math.max(0, (int) Math.ceil(reach / 16D));
    for (int cx = -chunkRadius; cx <= chunkRadius; cx++) {
      for (int cz = -chunkRadius; cz <= chunkRadius; cz++) {
        int chunkX = (center.blockX() >> 4) + cx;
        int chunkZ = (center.blockZ() >> 4) + cz;
        if (!world.isChunkLoaded(chunkX, chunkZ) || !AdaptApi.scheduler().owns(world, chunkX, chunkZ)) {
          continue;
        }
        for (BlockRef block : world.blockEntities(chunkX, chunkZ)) {
          if (accepts.test(block.type()) && distanceSquared(center, block) <= reachSquared) {
            found.add(block);
          }
        }
      }
    }
    found.sort(Comparator.comparingDouble((BlockRef block) -> distanceSquared(center, block)));
    return found.size() > limit ? List.copyOf(found.subList(0, limit)) : found;
  }

  /** Blocks of a type {@code accepts} within {@code reach} of {@code center}, scanned block by block, at most {@code limit}. */
  public static List<BlockRef> blocksAround(Loc center, int reach, int limit, Predicate<Id> accepts) {
    WorldRef world = center.world();
    List<BlockRef> found = new ArrayList<>();
    if (world == null || limit <= 0) {
      return found;
    }
    int reachSquared = reach * reach;
    int minY = Math.max(world.minHeight(), center.blockY() - reach);
    int maxY = Math.min(world.maxHeight() - 1, center.blockY() + reach);
    for (int dx = -reach; dx <= reach; dx++) {
      for (int dz = -reach; dz <= reach; dz++) {
        int x = center.blockX() + dx;
        int z = center.blockZ() + dz;
        if (!world.isChunkLoaded(x >> 4, z >> 4) || !AdaptApi.scheduler().owns(world, x >> 4, z >> 4)) {
          continue;
        }
        for (int y = minY; y <= maxY; y++) {
          int dy = y - center.blockY();
          if ((dx * dx) + (dy * dy) + (dz * dz) > reachSquared) {
            continue;
          }
          BlockRef block = world.blockAt(x, y, z);
          if (accepts.test(block.type())) {
            found.add(block);
          }
        }
      }
    }
    found.sort(Comparator.comparingDouble((BlockRef block) -> distanceSquared(center, block)));
    return found.size() > limit ? List.copyOf(found.subList(0, limit)) : found;
  }

  static double distanceSquared(Loc center, BlockRef block) {
    double dx = (block.x() + 0.5D) - center.x();
    double dy = (block.y() + 0.5D) - center.y();
    double dz = (block.z() + 0.5D) - center.z();
    return (dx * dx) + (dy * dy) + (dz * dz);
  }
}

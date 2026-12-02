package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Block counts around an enchanting table, kept a few seconds per table so the offers rolling again and again do
 * not search the same blocks again.
 */
final class TableScans {
  private static final long KEEP_MILLIS = 5_000L;
  private static final int LIMIT = 512;

  private final Map<String, Count> counts = new ConcurrentHashMap<>();

  private record Count(int found, long until) {
  }

  /** The centres of up to {@code max} matching blocks around the table, nearest layer first; not cached. */
  List<Vec3> sources(BlockRef table, int radius, Predicate<BlockRef> match, int max) {
    WorldRef world = table.world();
    List<Vec3> found = new ArrayList<>();
    for (int dy = 0; dy <= 2 && found.size() < max; dy++) {
      for (int dx = -radius; dx <= radius && found.size() < max; dx++) {
        for (int dz = -radius; dz <= radius && found.size() < max; dz++) {
          BlockRef block = world.blockAt(table.x() + dx, table.y() + dy, table.z() + dz);
          if ((dx != 0 || dz != 0 || dy != 0) && match.test(block)) {
            found.add(block.center().position());
          }
        }
      }
    }
    return found;
  }

  /** How many blocks within {@code radius} across and from one below to two above the table match. */
  int count(BlockRef table, int radius, Predicate<BlockRef> match) {
    String key = table.world().name() + ':' + table.x() + ':' + table.y() + ':' + table.z();
    long now = System.currentTimeMillis();
    Count cached = counts.get(key);
    if (cached != null && cached.until() > now) {
      return cached.found();
    }
    if (counts.size() > LIMIT) {
      counts.clear();
    }
    WorldRef world = table.world();
    int found = 0;
    for (int dx = -radius; dx <= radius; dx++) {
      for (int dz = -radius; dz <= radius; dz++) {
        for (int dy = -1; dy <= 2; dy++) {
          if ((dx != 0 || dz != 0 || dy != 0) && match.test(world.blockAt(table.x() + dx, table.y() + dy, table.z() + dz))) {
            found++;
          }
        }
      }
    }
    counts.put(key, new Count(found, now + KEEP_MILLIS));
    return found;
  }
}

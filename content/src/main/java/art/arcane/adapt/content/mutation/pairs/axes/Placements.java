package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocks the Axes and Architect abilities count as a player's recent placements, as Mason's Eraser counts them: the
 * blocks they placed by hand and the bridges Felled Bridge laid. Entries go stale after a while and the record is
 * bounded.
 */
final class Placements {
  private static final long FRESH_MILLIS = 300_000L;
  private static final int MAX_TRACKED = 8_192;
  private static final Map<Key, Placed> PLACED = new ConcurrentHashMap<>();

  private Placements() {
  }

  /** Records {@code block} as placed by {@code player} now. */
  static void record(PlayerRef player, BlockRef block) {
    if (PLACED.size() >= MAX_TRACKED) {
      long stale = System.currentTimeMillis() - FRESH_MILLIS;
      PLACED.entrySet().removeIf((Map.Entry<Key, Placed> entry) -> entry.getValue().at() < stale);
      if (PLACED.size() >= MAX_TRACKED) {
        return;
      }
    }
    PLACED.put(Key.of(block), new Placed(player.uuid(), System.currentTimeMillis()));
  }

  /** Whether {@code block} is a fresh placement of {@code player}. */
  static boolean placedBy(PlayerRef player, BlockRef block) {
    Placed placed = PLACED.get(Key.of(block));
    return placed != null && placed.owner().equals(player.uuid())
        && System.currentTimeMillis() - placed.at() <= FRESH_MILLIS;
  }

  /** Forgets {@code block}. */
  static void forget(BlockRef block) {
    PLACED.remove(Key.of(block));
  }

  /** Forgets every placement of {@code owner}. */
  static void forgetOwner(UUID owner) {
    PLACED.values().removeIf((Placed placed) -> placed.owner().equals(owner));
  }

  static void clear() {
    PLACED.clear();
  }

  private record Key(UUID world, BlockPos pos) {
    static Key of(BlockRef block) {
      return new Key(block.world().uid(), block.pos());
    }
  }

  private record Placed(UUID owner, long at) {
  }
}

package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The blocks each player placed lately, newest kept, as Mason's Eraser keeps its placement record. In memory only;
 * the owning ability feeds it from place and break events.
 */
final class PlacedBlocks {
  private final int perPlayer;
  private final Map<Key, UUID> owners = new ConcurrentHashMap<>();
  private final Map<UUID, Deque<Key>> order = new ConcurrentHashMap<>();

  PlacedBlocks(int perPlayer) {
    this.perPlayer = Math.max(1, perPlayer);
  }

  void placed(UUID player, BlockRef block) {
    Key key = Key.of(block);
    owners.put(key, player);
    Deque<Key> keys = order.computeIfAbsent(player, (UUID unused) -> new ArrayDeque<>());
    synchronized (keys) {
      keys.addLast(key);
      while (keys.size() > perPlayer) {
        Key oldest = keys.pollFirst();
        if (oldest != null) {
          owners.remove(oldest, player);
        }
      }
    }
  }

  void broken(BlockRef block) {
    owners.remove(Key.of(block));
  }

  boolean placedBy(UUID player, BlockRef block) {
    return player.equals(owners.get(Key.of(block)));
  }

  boolean any(UUID player) {
    Deque<Key> keys = order.get(player);
    return keys != null && !keys.isEmpty();
  }

  void forget(UUID player) {
    Deque<Key> keys = order.remove(player);
    if (keys != null) {
      synchronized (keys) {
        for (Key key : keys) {
          owners.remove(key, player);
        }
      }
    }
  }

  private record Key(UUID world, int x, int y, int z) {
    static Key of(BlockRef block) {
      return new Key(block.world().uid(), block.x(), block.y(), block.z());
    }
  }
}

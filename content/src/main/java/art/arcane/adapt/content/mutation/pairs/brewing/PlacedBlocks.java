package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** The blocks each player placed most recently, oldest forgotten first, and when they last placed one. */
final class PlacedBlocks {
  private final int cap;
  private final Map<UUID, Record> records = new ConcurrentHashMap<>();

  PlacedBlocks(int cap) {
    this.cap = cap;
  }

  void placed(UUID player, BlockRef block) {
    Record record = records.computeIfAbsent(player, (UUID ignored) -> new Record());
    synchronized (record) {
      Spot spot = Spot.of(block);
      if (record.spots.add(spot)) {
        record.order.addLast(spot);
      }
      while (record.order.size() > cap) {
        record.spots.remove(record.order.pollFirst());
      }
      record.lastPlacedAt = System.currentTimeMillis();
    }
  }

  void broken(BlockRef block) {
    Spot spot = Spot.of(block);
    for (Record record : records.values()) {
      synchronized (record) {
        if (record.spots.remove(spot)) {
          record.order.remove(spot);
        }
      }
    }
  }

  boolean has(UUID player, BlockRef block) {
    Record record = records.get(player);
    if (record == null) {
      return false;
    }
    synchronized (record) {
      return record.spots.contains(Spot.of(block));
    }
  }

  /** Milliseconds since the player last placed a block, or {@link Long#MAX_VALUE} when they never did. */
  long sinceLastPlaced(UUID player) {
    Record record = records.get(player);
    return record == null ? Long.MAX_VALUE : System.currentTimeMillis() - record.lastPlacedAt;
  }

  void forget(UUID player) {
    records.remove(player);
  }

  private static final class Record {
    private final Set<Spot> spots = new HashSet<>();
    private final Deque<Spot> order = new ArrayDeque<>();
    private long lastPlacedAt;
  }

  private record Spot(UUID world, BlockPos pos) {
    static Spot of(BlockRef block) {
      return new Spot(block.world().uid(), block.pos());
    }
  }
}

package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * The blocks each player placed that an ability cares about, newest kept, at most {@code cap} per player, each with
 * the time it was placed and the hotbar slot it came from. The record is kept in the player's own data, so it
 * survives logouts and restarts.
 */
public final class PlayerPlacements {
  private static final int LONGS_PER_SPOT = 4;
  private static final int SLOT_BITS = 8;
  private static final long SLOT_MASK = (1L << SLOT_BITS) - 1L;
  private final Map<UUID, LinkedHashMap<Spot, Long>> placed = new ConcurrentHashMap<>();
  private final DataKey<long[]> key;
  private final int cap;

  public PlayerPlacements(String key, int cap) {
    this.key = DataKey.adapt(key, DataCodecs.LONG_ARRAY);
    this.cap = Math.max(1, cap);
  }

  private record Spot(UUID world, BlockPos pos) {
  }

  private record Entry(Spot spot, long stamp) {
    long millis() {
      return stamp >>> SLOT_BITS;
    }

    int slot() {
      return (int) (stamp & SLOT_MASK);
    }
  }

  /** Records {@code block} as placed now from the player's held hotbar slot. */
  public void record(PlayerRef player, BlockRef block) {
    LinkedHashMap<Spot, Long> spots = spots(player);
    long stamp = (AdaptApi.clock().millis() << SLOT_BITS) | (player.inventory().heldSlot() & SLOT_MASK);
    long[] saved;
    synchronized (spots) {
      Spot spot = new Spot(block.world().uid(), block.pos());
      spots.remove(spot);
      spots.put(spot, stamp);
      Iterator<Spot> oldest = spots.keySet().iterator();
      while (spots.size() > cap && oldest.hasNext()) {
        oldest.next();
        oldest.remove();
      }
      saved = encode(spots);
    }
    player.data().set(key, saved);
  }

  /** The player's recorded blocks in {@code world} within {@code radius} of {@code center} that pass {@code keep}. */
  public List<BlockRef> near(PlayerRef player, WorldRef world, BlockPos center, double radius, Predicate<BlockRef> keep) {
    List<BlockRef> found = new ArrayList<>();
    for (Entry entry : within(player, world, center, radius)) {
      BlockRef block = world.blockAt(entry.spot().pos());
      if (keep.test(block)) {
        found.add(block);
      }
    }
    return found;
  }

  /**
   * The player's recorded blocks in loaded chunks, in any world, placed at or after {@code sinceMillis}, oldest
   * first. Blocks that are air now are left out.
   */
  public List<BlockRef> placedSince(PlayerRef player, long sinceMillis) {
    List<BlockRef> found = new ArrayList<>();
    for (Entry entry : copy(player)) {
      if (entry.millis() < sinceMillis) {
        continue;
      }
      WorldRef world = AdaptApi.platform().host().world(entry.spot().world());
      BlockPos pos = entry.spot().pos();
      if (world == null || !world.isChunkLoaded(pos.x() >> 4, pos.z() >> 4)) {
        continue;
      }
      BlockRef block = world.blockAt(pos);
      if (!block.isAir()) {
        found.add(block);
      }
    }
    return found;
  }

  /**
   * The player's recorded blocks in {@code world} within {@code radius} of {@code center} placed at least
   * {@code olderThanMillis} ago. Blocks in unloaded chunks and blocks that are air now are left out.
   */
  public List<BlockRef> placedSince(PlayerRef player, WorldRef world, BlockPos center, double radius,
                                    long olderThanMillis) {
    long latest = AdaptApi.clock().millis() - olderThanMillis;
    List<BlockRef> found = new ArrayList<>();
    for (Entry entry : within(player, world, center, radius)) {
      BlockPos pos = entry.spot().pos();
      if (entry.millis() > latest || !world.isChunkLoaded(pos.x() >> 4, pos.z() >> 4)) {
        continue;
      }
      BlockRef block = world.blockAt(pos);
      if (!block.isAir()) {
        found.add(block);
      }
    }
    return found;
  }

  /** When the player last placed a recorded block from hotbar {@code slot}, in millis; 0 when no record has one. */
  public long lastPlacedFrom(PlayerRef player, int slot) {
    long last = 0L;
    for (Entry entry : copy(player)) {
      if (entry.slot() == slot) {
        last = Math.max(last, entry.millis());
      }
    }
    return last;
  }

  /**
   * The player's recorded blocks in loaded chunks, in any world, that pass {@code keep}. A record whose block is loaded
   * and fails {@code keep} is dropped for good.
   */
  public List<BlockRef> standing(PlayerRef player, Predicate<BlockRef> keep) {
    LinkedHashMap<Spot, Long> spots = spots(player);
    List<BlockRef> found = new ArrayList<>();
    long[] saved = null;
    synchronized (spots) {
      Iterator<Spot> each = spots.keySet().iterator();
      while (each.hasNext()) {
        Spot spot = each.next();
        WorldRef world = AdaptApi.platform().host().world(spot.world());
        BlockPos pos = spot.pos();
        if (world == null || !world.isChunkLoaded(pos.x() >> 4, pos.z() >> 4)) {
          continue;
        }
        BlockRef block = world.blockAt(pos);
        if (keep.test(block)) {
          found.add(block);
        } else {
          each.remove();
          saved = encode(spots);
        }
      }
    }
    if (saved != null) {
      player.data().set(key, saved);
    }
    return found;
  }

  /** Drops the player's record from memory; their data keeps it for the next login. */
  public void forget(UUID player) {
    placed.remove(player);
  }

  private List<Entry> within(PlayerRef player, WorldRef world, BlockPos center, double radius) {
    double reach = radius * radius;
    List<Entry> found = new ArrayList<>();
    for (Entry entry : copy(player)) {
      BlockPos pos = entry.spot().pos();
      double dx = pos.x() - center.x();
      double dy = pos.y() - center.y();
      double dz = pos.z() - center.z();
      if (entry.spot().world().equals(world.uid()) && (dx * dx) + (dy * dy) + (dz * dz) <= reach) {
        found.add(entry);
      }
    }
    return found;
  }

  private List<Entry> copy(PlayerRef player) {
    LinkedHashMap<Spot, Long> spots = spots(player);
    List<Entry> copy = new ArrayList<>();
    synchronized (spots) {
      for (Map.Entry<Spot, Long> spot : spots.entrySet()) {
        copy.add(new Entry(spot.getKey(), spot.getValue()));
      }
    }
    return copy;
  }

  private LinkedHashMap<Spot, Long> spots(PlayerRef player) {
    return placed.computeIfAbsent(player.uuid(), (UUID id) -> decode(player.data().get(key)));
  }

  private static long[] encode(LinkedHashMap<Spot, Long> spots) {
    long[] packed = new long[spots.size() * LONGS_PER_SPOT];
    int i = 0;
    for (Map.Entry<Spot, Long> spot : spots.entrySet()) {
      packed[i++] = spot.getKey().world().getMostSignificantBits();
      packed[i++] = spot.getKey().world().getLeastSignificantBits();
      packed[i++] = spot.getKey().pos().asLong();
      packed[i++] = spot.getValue();
    }
    return packed;
  }

  private static LinkedHashMap<Spot, Long> decode(long[] packed) {
    LinkedHashMap<Spot, Long> spots = new LinkedHashMap<>();
    if (packed == null) {
      return spots;
    }
    for (int i = 0; i + LONGS_PER_SPOT <= packed.length; i += LONGS_PER_SPOT) {
      spots.put(new Spot(new UUID(packed[i], packed[i + 1]), BlockPos.fromLong(packed[i + 2])), packed[i + 3]);
    }
    return spots;
  }
}

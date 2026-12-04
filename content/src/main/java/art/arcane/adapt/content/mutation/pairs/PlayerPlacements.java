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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * The blocks each player placed that an ability cares about, newest kept, at most {@code cap} per player. The record is
 * kept in the player's own data, so it survives logouts and restarts.
 */
public final class PlayerPlacements {
  private static final int LONGS_PER_SPOT = 3;
  private final Map<UUID, LinkedHashSet<Spot>> placed = new ConcurrentHashMap<>();
  private final DataKey<long[]> key;
  private final int cap;

  public PlayerPlacements(String key, int cap) {
    this.key = DataKey.adapt(key, DataCodecs.LONG_ARRAY);
    this.cap = Math.max(1, cap);
  }

  private record Spot(UUID world, BlockPos pos) {
  }

  public void record(PlayerRef player, BlockRef block) {
    LinkedHashSet<Spot> spots = spots(player);
    long[] saved;
    synchronized (spots) {
      Spot spot = new Spot(block.world().uid(), block.pos());
      spots.remove(spot);
      spots.add(spot);
      Iterator<Spot> oldest = spots.iterator();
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
    LinkedHashSet<Spot> spots = spots(player);
    List<BlockRef> found = new ArrayList<>();
    double reach = radius * radius;
    List<Spot> copy;
    synchronized (spots) {
      copy = new ArrayList<>(spots);
    }
    for (Spot spot : copy) {
      BlockPos pos = spot.pos();
      double dx = pos.x() - center.x();
      double dy = pos.y() - center.y();
      double dz = pos.z() - center.z();
      if (spot.world().equals(world.uid()) && (dx * dx) + (dy * dy) + (dz * dz) <= reach) {
        BlockRef block = world.blockAt(pos);
        if (keep.test(block)) {
          found.add(block);
        }
      }
    }
    return found;
  }

  /**
   * The player's recorded blocks in loaded chunks, in any world, that pass {@code keep}. A record whose block is loaded
   * and fails {@code keep} is dropped for good.
   */
  public List<BlockRef> standing(PlayerRef player, Predicate<BlockRef> keep) {
    LinkedHashSet<Spot> spots = spots(player);
    List<BlockRef> found = new ArrayList<>();
    long[] saved = null;
    synchronized (spots) {
      Iterator<Spot> each = spots.iterator();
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

  private LinkedHashSet<Spot> spots(PlayerRef player) {
    return placed.computeIfAbsent(player.uuid(), (UUID id) -> decode(player.data().get(key)));
  }

  private static long[] encode(LinkedHashSet<Spot> spots) {
    long[] packed = new long[spots.size() * LONGS_PER_SPOT];
    int i = 0;
    for (Spot spot : spots) {
      packed[i++] = spot.world().getMostSignificantBits();
      packed[i++] = spot.world().getLeastSignificantBits();
      packed[i++] = spot.pos().asLong();
    }
    return packed;
  }

  private static LinkedHashSet<Spot> decode(long[] packed) {
    LinkedHashSet<Spot> spots = new LinkedHashSet<>();
    if (packed == null) {
      return spots;
    }
    for (int i = 0; i + LONGS_PER_SPOT <= packed.length; i += LONGS_PER_SPOT) {
      spots.add(new Spot(new UUID(packed[i], packed[i + 1]), BlockPos.fromLong(packed[i + 2])));
    }
    return spots;
  }
}

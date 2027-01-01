package art.arcane.adapt.engine.data;

import art.arcane.volmlib.util.mantle.runtime.Mantle;

import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** The regions around one world's players, from block positions reported by the threads that own them. */
final class PlayerRegions {
  // Far enough that a player on an elytra or an ice boat arrives after the read.
  static final int REACH_BLOCKS = 96;
  // Within this distance of a region its next block event is likely in it.
  static final int EDGE_BLOCKS = 16;

  private final Map<UUID, Spot> spots = new ConcurrentHashMap<>();

  /**
   * Records where a player is and returns the regions that just came within reach or up to the edge. A player who stays
   * near a region does not ask for it again, so one nobody enters can still be evicted.
   */
  Set<Long> move(UUID player, int x, int z) {
    Spot next = new Spot(x, z);
    Spot last = spots.put(player, next);
    Set<Long> entered = new HashSet<>();
    addEntered(entered, last, next, REACH_BLOCKS);
    addEntered(entered, last, next, EDGE_BLOCKS);
    return entered;
  }

  /** Forgets every player who is not in {@code present}. */
  void retain(Collection<UUID> present) {
    spots.keySet().retainAll(present);
  }

  /** Regions with a player in or right beside them. Evicting one would make its next block event read it from disk. */
  Set<Long> occupied() {
    Set<Long> occupied = new HashSet<>();
    for (Spot spot : spots.values()) {
      addEntered(occupied, null, spot, EDGE_BLOCKS);
    }
    return occupied;
  }

  private static void addEntered(Set<Long> regions, Spot last, Spot next, int distance) {
    for (int regionX = (next.x() - distance) >> 9; regionX <= (next.x() + distance) >> 9; regionX++) {
      for (int regionZ = (next.z() - distance) >> 9; regionZ <= (next.z() + distance) >> 9; regionZ++) {
        if (last == null || !last.isWithin(distance, regionX, regionZ)) {
          regions.add(Mantle.key(regionX, regionZ));
        }
      }
    }
  }

  private record Spot(int x, int z) {
    private boolean isWithin(int distance, int regionX, int regionZ) {
      return regionX >= (x - distance) >> 9 && regionX <= (x + distance) >> 9
          && regionZ >= (z - distance) >> 9 && regionZ <= (z + distance) >> 9;
    }
  }
}

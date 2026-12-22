package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * When each player was last in each biome, and the biome they just arrived in. A biome is fresh when the player has not
 * been in it for the window, or never since joining; walking into a fresh biome makes it the pending arrival.
 */
final class BiomeArrivals {
  private final Map<UUID, Map<Id, Long>> seen;
  private final Map<UUID, Id> arrival;

  BiomeArrivals(Map<UUID, Map<Id, Long>> seen, Map<UUID, Id> arrival) {
    this.seen = seen;
    this.arrival = arrival;
  }

  /** Starts the player's record in the biome they joined in; that biome is no arrival. */
  void seed(UUID player, Id biome, long now) {
    times(player).put(biome, now);
    arrival.remove(player);
  }

  /** The player is standing in {@code biome}: it becomes the arrival when fresh, and walking on into a stale one drops it. */
  void walk(UUID player, Id biome, long now, long window) {
    Long last = times(player).put(biome, now);
    if (last == null || now - last > window) {
      arrival.put(player, biome);
    } else if (!biome.equals(arrival.get(player))) {
      arrival.remove(player);
    }
  }

  /** The player landed hard in {@code biome}; whether it is the first landing since arriving there fresh. */
  boolean land(UUID player, Id biome, long now, long window) {
    Long last = times(player).put(biome, now);
    boolean fresh = biome.equals(arrival.get(player)) || last == null || now - last > window;
    if (fresh) {
      arrival.remove(player);
    }
    return fresh;
  }

  private Map<Id, Long> times(UUID player) {
    return seen.computeIfAbsent(player, (UUID id) -> new ConcurrentHashMap<>());
  }
}

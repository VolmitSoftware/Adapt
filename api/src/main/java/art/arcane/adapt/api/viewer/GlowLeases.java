package art.arcane.adapt.api.viewer;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** The latest timed glow per layer, target and viewer, so only the newest timer lifts a refreshed glow. */
final class GlowLeases {
  private static final AtomicLong NEXT = new AtomicLong();
  private static final Map<Key, Long> LATEST = new ConcurrentHashMap<>();

  private GlowLeases() {
  }

  /** Starts a new lease and returns its generation; any earlier lease on the same key is superseded. */
  static long renew(GlowLayer layer, UUID target, UUID viewer) {
    long generation = NEXT.incrementAndGet();
    LATEST.put(new Key(layer, target, viewer), generation);
    return generation;
  }

  /** Ends the lease when {@code generation} is still the latest; false when a newer lease took over. */
  static boolean expire(GlowLayer layer, UUID target, UUID viewer, long generation) {
    return LATEST.remove(new Key(layer, target, viewer), generation);
  }

  private record Key(GlowLayer layer, UUID target, UUID viewer) {
  }
}

package art.arcane.adapt.engine.xp;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Pays a killer for the same player victim once per window. Every skill reading one death claims within
 * {@link #SAME_DEATH_MILLIS} of the first claim, so they all agree on it; a respawned victim cannot die again that fast.
 */
final class PlayerKillLedger {
  static final long WINDOW_MILLIS = 600_000L;
  private static final long SAME_DEATH_MILLIS = 1_000L;
  private static final int MAX_ENTRIES = 4_096;

  private final Map<String, Long> paidAt = new LinkedHashMap<>();

  synchronized boolean claim(UUID killer, UUID victim, long now) {
    String key = killer + ":" + victim;
    Long paid = paidAt.get(key);
    if (paid != null && now - paid < WINDOW_MILLIS) {
      return now - paid < SAME_DEATH_MILLIS;
    }
    paidAt.remove(key);
    trim(now);
    paidAt.put(key, now);
    return true;
  }

  private void trim(long now) {
    paidAt.values().removeIf((Long paid) -> now - paid >= WINDOW_MILLIS);
    Iterator<Long> oldest = paidAt.values().iterator();
    while (paidAt.size() >= MAX_ENTRIES && oldest.hasNext()) {
      oldest.next();
      oldest.remove();
    }
  }
}

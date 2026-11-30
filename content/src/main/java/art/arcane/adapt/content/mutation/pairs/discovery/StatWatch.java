package art.arcane.adapt.content.mutation.pairs.discovery;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tells whether a parent adaptation acted during one event, by a stat counter it raises each time it does: read the
 * counter in a LOWEST handler and again in a MONITOR handler of the same event.
 */
public final class StatWatch {
  /** Raised by Experimental Resistance on every save. */
  public static final String RESIST_SAVES = "discovery.xp-resist.saves";
  /** Raised by Cartographer Pulse on every pulse that found a structure. */
  public static final String PULSES = "discovery.cartographer-pulse.pulses";

  private final Map<UUID, Double> before = new ConcurrentHashMap<>();

  public void before(UUID playerId, double value) {
    before.put(playerId, value);
  }

  /** Whether the counter rose since {@link #before}; forgets the reading either way. */
  public boolean rose(UUID playerId, double value) {
    Double was = before.remove(playerId);
    return was != null && value > was;
  }

  public void forget(UUID playerId) {
    before.remove(playerId);
  }
}

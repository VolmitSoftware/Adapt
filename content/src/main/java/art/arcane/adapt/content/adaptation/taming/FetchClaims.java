package art.arcane.adapt.content.adaptation.taming;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The wolves out on a trip and the drops they run for, shared by every ability that sends wolves, so no two send the
 * same wolf or chase the same drop.
 */
public final class FetchClaims {
  private static final Map<UUID, Trip> TRIPS = new ConcurrentHashMap<>();

  private FetchClaims() {
  }

  /** A trip that holds claims. */
  public interface Trip {
    /** Ends the trip and frees its claims. */
    void callOff();
  }

  /** Whether a trip holds this wolf or drop. */
  public static boolean taken(UUID id) {
    return TRIPS.containsKey(id);
  }

  /** Claims a wolf or a drop for {@code trip}; false when a trip holds it already. */
  public static boolean claim(UUID id, Trip trip) {
    return TRIPS.putIfAbsent(id, trip) == null;
  }

  /** Frees a wolf or a drop, unless another trip holds it by now. */
  public static void release(UUID id, Trip trip) {
    TRIPS.remove(id, trip);
  }

  /** Ends the trip that holds this wolf or drop, if there is one. */
  public static void callOff(UUID id) {
    Trip trip = TRIPS.get(id);
    if (trip != null) {
      trip.callOff();
    }
  }
}

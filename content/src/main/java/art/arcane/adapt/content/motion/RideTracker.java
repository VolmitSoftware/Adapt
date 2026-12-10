package art.arcane.adapt.content.motion;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/**
 * Follows riders of one adaptation or skill and measures how far they travel. The mod loaders fire PlayerMoveEvent for
 * every passenger; Bukkit fires it for the player who steers and for boat and minecart passengers, but never for a
 * passenger of a living mount they do not steer, so the owner feeds both its move handler and its tick here. Each sample
 * counts only the travel since the last counted one, so a ride counts once on every platform. The owner ticks only
 * while {@link #riding()}.
 */
public final class RideTracker {
  private static final double MIN_STEP = 0.1D;
  private static final double MAX_STEP = 100D;
  private static final long SAMPLE_MILLIS = 500L;

  /** What the owner does with a tracked rider. */
  public interface Ride {
    /** Every sample while the rider sits on a tracked vehicle, moving or not. */
    default void riding(PlayerRef rider, EntityRef vehicle) {
    }

    /** Horizontal blocks travelled since the last counted sample. */
    void rode(PlayerRef rider, EntityRef vehicle, double distance);
  }

  private final Map<UUID, Loc> counted;
  private final Predicate<EntityRef> vehicles;
  private final Ride ride;
  private final AtomicLong nextSampleAt = new AtomicLong();

  /** {@code counted} is the owner's own player state, so riders who leave are forgotten. */
  public RideTracker(Map<UUID, Loc> counted, Predicate<EntityRef> vehicles, Ride ride) {
    this.counted = counted;
    this.vehicles = vehicles;
    this.ride = ride;
  }

  public boolean riding() {
    return !counted.isEmpty();
  }

  /** Starts following a rider who just mounted, or who learned the owner mid-ride. */
  public void mounted(PlayerRef rider, EntityRef vehicle) {
    if (vehicle != null && vehicles.test(vehicle)) {
      counted.putIfAbsent(rider.uuid(), rider.location());
    }
  }

  /** From the owner's PlayerMoveEvent handler, on platforms that fire it for passengers; only followed riders count. */
  public void moved(PlayerRef rider, Loc to) {
    if (to != null && counted.containsKey(rider.uuid())) {
      sample(rider, to);
    }
  }

  public void forget(UUID rider) {
    counted.remove(rider);
  }

  /**
   * From the owner's onTick: samples each rider at most every {@value #SAMPLE_MILLIS} ms, through {@code onPlayerThread},
   * the owner's way of running work on a player's thread.
   */
  public void tick(BiConsumer<PlayerRef, Runnable> onPlayerThread) {
    long now = System.currentTimeMillis();
    long due = nextSampleAt.get();
    if (counted.isEmpty() || now < due || !nextSampleAt.compareAndSet(due, now + SAMPLE_MILLIS)) {
      return;
    }
    for (UUID id : List.copyOf(counted.keySet())) {
      PlayerRef rider = AdaptApi.platform().host().player(id);
      if (rider == null || !rider.isOnline()) {
        counted.remove(id);
        continue;
      }
      onPlayerThread.accept(rider, () -> sample(rider, rider.location()));
    }
  }

  private void sample(PlayerRef rider, Loc at) {
    UUID id = rider.uuid();
    EntityRef vehicle = rider.vehicle();
    if (vehicle == null || !vehicles.test(vehicle)) {
      counted.remove(id);
      return;
    }
    Loc previous = counted.putIfAbsent(id, at);
    if (previous == null) {
      ride.riding(rider, vehicle);
      return;
    }
    if (previous.sameWorld(at)) {
      double dx = at.x() - previous.x();
      double dz = at.z() - previous.z();
      double distance = Math.sqrt(dx * dx + dz * dz);
      if (distance < MIN_STEP) {
        ride.riding(rider, vehicle);
        return;
      }
      if (distance < MAX_STEP) {
        ride.rode(rider, vehicle, distance);
      }
    }
    counted.put(id, at);
    ride.riding(rider, vehicle);
  }
}

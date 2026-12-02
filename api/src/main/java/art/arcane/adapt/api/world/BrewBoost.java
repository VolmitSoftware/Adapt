package art.arcane.adapt.api.world;

import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Extra progress for brews that run on their own tick counter instead of the stand's timer (Adapt recipes and potion
 * mixes). Heat that speeds a stand adds ticks here while such a brew runs, and the brew spends them on its next tick.
 */
@ApiStatus.Internal
public final class BrewBoost {
  private static final Map<BlockRef, AtomicInteger> RUNNING = new ConcurrentHashMap<>();

  private BrewBoost() {
  }

  /** Marks a counter-run brew as started on the stand; the returned counter collects the ticks heat adds to it. */
  public static AtomicInteger begin(BlockRef stand) {
    AtomicInteger counter = new AtomicInteger();
    RUNNING.put(Objects.requireNonNull(stand, "stand"), counter);
    return counter;
  }

  /** Forgets the brew that owns {@code counter}; a newer brew on the same stand stays. */
  public static void end(BlockRef stand, AtomicInteger counter) {
    RUNNING.remove(stand, counter);
  }

  /** Adds {@code ticks} of progress to the counter-run brew on the stand; false when none runs there. */
  public static boolean hasten(BlockRef stand, int ticks) {
    AtomicInteger counter = RUNNING.get(stand);
    if (counter == null) {
      return false;
    }
    counter.addAndGet(Math.max(0, ticks));
    return true;
  }
}

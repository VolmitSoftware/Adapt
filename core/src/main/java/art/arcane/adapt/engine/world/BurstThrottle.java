package art.arcane.adapt.engine.world;

import java.util.concurrent.atomic.AtomicLong;

/** Lets one burst through per interval, so a run of triggers in quick succession draws a single effect. */
final class BurstThrottle {
  private final long intervalMillis;
  private final AtomicLong allowedAt = new AtomicLong();

  BurstThrottle(long intervalMillis) {
    this.intervalMillis = intervalMillis;
  }

  boolean take(long now) {
    long next = allowedAt.get();
    return now >= next && allowedAt.compareAndSet(next, now + intervalMillis);
  }
}

package art.arcane.adapt.engine.tick;

/**
 * How close recent server ticks came to the 50 ms limit: 0 while they stay under 30 ms, 1 at the limit. A single slow
 * tick moves it only part of the way, and it is back at 0 a second after the load ends. It stays 0 where the platform
 * reports no tick times: Spigot, Folia and modded servers.
 */
public final class TickPressure {
  private static final double CALM_MILLIS = 30D;
  private static final double LIMIT_MILLIS = 50D;
  private static final double RISE_SHARE = 0.3D;
  private static final double FALL_PER_TICK = 0.05D;
  private static volatile double current;

  private TickPressure() {
  }

  public static double current() {
    return current;
  }

  /** Called by the platform once per tick, always from the same thread, with the time the tick's work took. */
  public static void record(double tickMillis) {
    if (!(tickMillis >= 0D)) {
      return;
    }
    double target = Math.clamp((tickMillis - CALM_MILLIS) / (LIMIT_MILLIS - CALM_MILLIS), 0D, 1D);
    double previous = current;
    current = target > previous
        ? previous + (target - previous) * RISE_SHARE
        : Math.max(target, previous - FALL_PER_TICK);
  }

  public static void reset() {
    current = 0D;
  }
}

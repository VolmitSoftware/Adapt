package art.arcane.adapt.client.link;

import art.arcane.adapt.api.fx.FxPriority;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * The per-player {@code adapt:fx} byte budget of one server tick. Each priority may fill the budget up to its share,
 * so ambient frames stop first and gameplay frames last; gameplay may overrun the budget once.
 */
public final class FidelityBudget {
  private static final long TICK_MILLIS = 50L;

  private final int bytesPerTick;
  private final LongSupplier clock;
  private final Map<UUID, Window> windows = new ConcurrentHashMap<>();

  public FidelityBudget(int bytesPerTick, LongSupplier clock) {
    if (bytesPerTick <= 0) {
      throw new IllegalArgumentException("bytesPerTick must be positive");
    }
    this.bytesPerTick = bytesPerTick;
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  /** Spends {@code bytes} of the player's tick and returns true, or returns false and spends nothing. */
  public boolean admit(UUID player, int bytes, FxPriority priority) {
    Window window = windows.computeIfAbsent(player, (UUID ignored) -> new Window());
    long tick = clock.getAsLong() / TICK_MILLIS;
    synchronized (window) {
      if (window.tick != tick) {
        window.tick = tick;
        window.spent = 0;
      }
      long ceiling = ceiling(priority);
      if (window.spent + bytes > ceiling && !(priority == FxPriority.GAMEPLAY && window.spent < bytesPerTick)) {
        return false;
      }
      window.spent += bytes;
      return true;
    }
  }

  public void forget(UUID player) {
    windows.remove(player);
  }

  public void clear() {
    windows.clear();
  }

  private long ceiling(FxPriority priority) {
    if (priority == null) {
      return bytesPerTick * 4L / 10L;
    }
    switch (priority) {
      case GAMEPLAY:
        return bytesPerTick;
      case COMBAT:
        return bytesPerTick * 9L / 10L;
      case TRANSITION:
        return bytesPerTick * 3L / 4L;
      case TRAIL:
        return bytesPerTick * 6L / 10L;
      default:
        return bytesPerTick * 4L / 10L;
    }
  }

  private static final class Window {
    private long tick = Long.MIN_VALUE;
    private long spent;
  }
}

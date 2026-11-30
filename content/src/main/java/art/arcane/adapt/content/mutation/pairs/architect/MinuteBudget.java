package art.arcane.adapt.content.mutation.pairs.architect;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** A per-player allowance that refills every minute, for abilities limited to so many uses a minute. */
final class MinuteBudget {
  private static final long MINUTE = 60_000L;
  private final Map<UUID, Window> windows = new ConcurrentHashMap<>();

  private record Window(long startMillis, int used) {
  }

  /** How many of {@code allowed} the player has left this minute. */
  int left(UUID player, int allowed) {
    Window window = windows.get(player);
    long now = System.currentTimeMillis();
    if (window == null || now - window.startMillis() >= MINUTE) {
      return allowed;
    }
    return Math.max(0, allowed - window.used());
  }

  /** Counts {@code amount} uses for the player this minute. */
  void spend(UUID player, int amount) {
    long now = System.currentTimeMillis();
    windows.compute(player, (UUID id, Window window) -> window == null || now - window.startMillis() >= MINUTE
        ? new Window(now, amount) : new Window(window.startMillis(), window.used() + amount));
  }

  void forget(UUID player) {
    windows.remove(player);
  }
}

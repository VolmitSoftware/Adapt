package art.arcane.adapt.util.common.input;

import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInputEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Jump presses from the player input packet, counted as they arrive. Moves are not posted for a player hovering near
 * the top of a jump, so a tap released and pressed again between two moves shows only in this count.
 */
public final class InputJumps {
  private static final Map<UUID, Key> KEYS = new ConcurrentHashMap<>();

  /** How many times the player's jump key went down since they joined. */
  public static long presses(UUID playerId) {
    Key key = KEYS.get(playerId);
    return key == null ? 0L : key.presses;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInputEvent e) {
    boolean down = e.input().jump();
    Key key = KEYS.computeIfAbsent(e.player().uuid(), (UUID unused) -> new Key());
    synchronized (key) {
      if (down && !key.down) {
        key.presses++;
      }
      key.down = down;
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    KEYS.remove(e.player().uuid());
  }

  private static final class Key {
    private volatile boolean down;
    private volatile long presses;
  }
}

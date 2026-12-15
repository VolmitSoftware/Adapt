package art.arcane.adapt.bukkit.event;

import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.bukkit.animation.ServerJabs;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;

import java.util.Map;
import java.util.WeakHashMap;

/** Paper runs a spear jab without firing its ordinary player arm-swing event. */
final class SpearJabs {
  private final Map<Player, Seen> seen = new WeakHashMap<>();
  private volatile boolean available = true;

  boolean started(Player player, Event event) {
    if (!available) {
      return false;
    }
    Object swing;
    try {
      swing = ServerJabs.current(player);
    } catch (LinkageError failure) {
      available = false;
      AdaptLog.warn("Spear jab animations are unavailable on this server build", failure);
      return false;
    }
    return swing != null && firstDispatch(player, swing, NativeDispatchIds.of(event));
  }

  // Each bus priority gets its own translation of the same client tick. Only the first tick of the stab counts.
  synchronized boolean firstDispatch(Player player, Object swing, long dispatch) {
    Seen prior = seen.get(player);
    if (prior != null && (prior.swing == swing || (swing instanceof Integer && swing.equals(prior.swing)))) {
      return prior.dispatch == dispatch;
    }
    seen.put(player, new Seen(swing, dispatch));
    return true;
  }

  private record Seen(Object swing, long dispatch) {
  }
}

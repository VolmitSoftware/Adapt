package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.engine.tick.TickPressure;
import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

/** Feeds {@link TickPressure} from Paper's tick end event. Paper only: load it after checking for Paper. */
final class PaperTickTimes implements Listener {
  private PaperTickTimes() {
  }

  static Listener start(Plugin plugin) {
    PaperTickTimes listener = new PaperTickTimes();
    plugin.getServer().getPluginManager().registerEvent(ServerTickEndEvent.class, listener, EventPriority.MONITOR,
        (Listener ignored, Event event) -> record(event), plugin);
    return listener;
  }

  static void record(Event event) {
    if (event instanceof ServerTickEndEvent ended) {
      TickPressure.record(ended.getTickDuration());
    }
  }

  static void stop(Listener listener) {
    HandlerList.unregisterAll(listener);
    TickPressure.reset();
  }
}

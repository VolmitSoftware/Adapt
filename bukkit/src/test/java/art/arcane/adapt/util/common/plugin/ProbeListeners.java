package art.arcane.adapt.util.common.plugin;

import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.player.PlayerAttemptPickupItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerPickupItemEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredListener;

import java.util.List;
import java.util.function.Consumer;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Another plugin's listeners on the real handler lists the probes walk; close to take them all off again. */
final class ProbeListeners implements AutoCloseable {
  @SuppressWarnings("deprecation")
  private static final List<HandlerList> PROBED = List.of(
      BlockBreakEvent.getHandlerList(),
      BlockPlaceEvent.getHandlerList(),
      PlayerInteractEvent.getHandlerList(),
      PlayerInteractEntityEvent.getHandlerList(),
      PlayerAttemptPickupItemEvent.getHandlerList(),
      PlayerPickupItemEvent.getHandlerList(),
      EntityPickupItemEvent.getHandlerList());

  private final Listener owner = new Listener() {
  };
  private final Plugin plugin = mock(Plugin.class);

  ProbeListeners() {
    when(plugin.isEnabled()).thenReturn(true);
    when(plugin.getName()).thenReturn("Other");
  }

  /** Runs {@code action} for every probed event at {@code priority}. */
  ProbeListeners every(EventPriority priority, Consumer<Event> action) {
    for (HandlerList handlers : PROBED) {
      handlers.register(new RegisteredListener(owner, (Listener ignored, Event event) -> action.accept(event), priority,
          plugin, false));
    }
    return this;
  }

  @Override
  public void close() {
    HandlerList.unregisterAll(owner);
  }
}

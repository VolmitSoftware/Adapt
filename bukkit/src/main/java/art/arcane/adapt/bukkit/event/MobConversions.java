package art.arcane.adapt.bukkit.event;

import org.bukkit.entity.Entity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityTransformEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Bukkit fires the transform event right before it adds each converted or split mob, on the same thread, and the spawn
 * event does not name the mob it came from. The last transform on each thread is kept so the spawn translation can.
 */
public final class MobConversions implements Listener {
  private static final ThreadLocal<Transform> LAST = new ThreadLocal<>();

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityTransformEvent event) {
    Set<UUID> results = new HashSet<>();
    for (Entity result : event.getTransformedEntities()) {
      results.add(result.getUniqueId());
    }
    LAST.set(new Transform(event.getEntity(), results));
  }

  /** The mob {@code spawned} was converted or split from, when this thread just transformed it; otherwise null. */
  static Entity source(Entity spawned) {
    Transform last = LAST.get();
    return last != null && last.results().contains(spawned.getUniqueId()) ? last.source() : null;
  }

  private record Transform(Entity source, Set<UUID> results) {
  }
}

package art.arcane.adapt.gameplay.demo;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.EntityTeleportEvent;
import org.bukkit.event.entity.PlayerLeashEntityEvent;

/**
 * Keeps the backdrop animals where the template put them: no damage, death, fire, teleport, portal, targeting a player,
 * riding or leashing. The fixture's own restore moves them through {@link #allowing}.
 */
public final class BackdropGuard implements Listener {
    public static final String TAG = "adapt_backdrop";
    private static int allowed;

    public static boolean backdrop(Entity entity) {
        return entity != null && entity.getScoreboardTags().contains(TAG);
    }

    /** Runs a fixture teleport of backdrop entities past the guard. */
    static void allowing(Runnable action) {
        allowed++;
        try {
            action.run();
        } finally {
            allowed--;
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void teleport(EntityTeleportEvent event) {
        if (allowed == 0 && backdrop(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void damage(EntityDamageEvent event) {
        if (backdrop(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void death(EntityDeathEvent event) {
        if (backdrop(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void combust(EntityCombustEvent event) {
        if (backdrop(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void target(EntityTargetEvent event) {
        if (backdrop(event.getEntity()) && event.getTarget() instanceof Player) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void portal(EntityPortalEvent event) {
        if (backdrop(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void mount(EntityMountEvent event) {
        if (backdrop(event.getMount()) || backdrop(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void leash(PlayerLeashEntityEvent event) {
        if (backdrop(event.getEntity())) {
            event.setCancelled(true);
        }
    }
}

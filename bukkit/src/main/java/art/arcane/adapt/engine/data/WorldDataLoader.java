package art.arcane.adapt.engine.data;

import art.arcane.adapt.Adapt;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.event.world.WorldSaveEvent;
import org.bukkit.event.world.WorldUnloadEvent;

/**
 * Ties each world's mantle data to the world: opened when the world loads, so a pending Spatial migration runs at
 * startup or world load and not inside the first block event that asks for the data, written when the world saves and
 * closed when it unloads. The saved data around a player who joins or teleports is read ahead.
 */
public final class WorldDataLoader implements Listener {
  public static void load(Iterable<World> worlds) {
    for (World world : worlds) {
      load(world);
    }
  }

  private static void load(World world) {
    try {
      WorldData.load(world);
    } catch (RuntimeException failure) {
      Adapt.error("Could not open the mantle data of world " + world.getName(), failure);
    }
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void on(WorldLoadEvent event) {
    load(event.getWorld());
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void on(WorldSaveEvent event) {
    WorldData.save(event.getWorld());
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(WorldUnloadEvent event) {
    WorldData.unload(event.getWorld());
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent event) {
    Player player = event.getPlayer();
    WorldData.arrive(player.getUniqueId(), player.getLocation());
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerTeleportEvent event) {
    WorldData.arrive(event.getPlayer().getUniqueId(), event.getTo());
  }
}

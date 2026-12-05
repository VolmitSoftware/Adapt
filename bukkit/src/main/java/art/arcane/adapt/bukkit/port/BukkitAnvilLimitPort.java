package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.world.AnvilLimitPort;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.view.AnvilView;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Raises the maximum repair cost of an anvil as a lifted player opens it, so the server works out results past the
 * limit; the anvil prepare translation then refuses any result whose settled cost still reaches the anvil's own limit.
 */
public final class BukkitAnvilLimitPort implements AnvilLimitPort, Listener {
  private static final List<LiftHook> HOOKS = new CopyOnWriteArrayList<>();
  private static final Map<UUID, Integer> LIFTED = new ConcurrentHashMap<>();

  static BukkitAnvilLimitPort install(Plugin plugin) {
    BukkitAnvilLimitPort port = new BukkitAnvilLimitPort();
    plugin.getServer().getPluginManager().registerEvents(port, plugin);
    return port;
  }

  void uninstall() {
    HandlerList.unregisterAll(this);
    LIFTED.clear();
  }

  @Override
  public boolean available() {
    return true;
  }

  @Override
  public Subscription onLift(LiftHook hook) {
    if (hook == null) {
      return Subscription.NONE;
    }
    HOOKS.add(hook);
    return () -> HOOKS.remove(hook);
  }

  /** Whether the lifted player's anvil must refuse a result settled at {@code cost} levels. */
  public static boolean refuses(Player player, int cost) {
    if (LIFTED.isEmpty()) {
      return false;
    }
    Integer limit = LIFTED.get(player.getUniqueId());
    return limit != null && cost >= limit && player.getGameMode() != GameMode.CREATIVE;
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(InventoryOpenEvent event) {
    if (HOOKS.isEmpty() || !(event.getView() instanceof AnvilView anvil) || !(event.getPlayer() instanceof Player player)) {
      return;
    }
    for (LiftHook hook : HOOKS) {
      if (hook.lifts(BukkitRefs.player(player))) {
        LIFTED.put(player.getUniqueId(), anvil.getMaximumRepairCost());
        anvil.setMaximumRepairCost(Integer.MAX_VALUE);
        return;
      }
    }
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void on(InventoryCloseEvent event) {
    LIFTED.remove(event.getPlayer().getUniqueId());
  }
}

package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.world.DestroySpeedPort;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;

/**
 * Harvest checks on Bukkit. Speed hooks stay unavailable ({@link #available()} is false; content keeps its own break
 * speed modifiers). A block the held item cannot harvest drops its tool-free loot when a harvest hook allows it; the
 * drops spawn after protection plugins let the break through, and Bukkit's drop-item event does not see them.
 */
public final class BukkitDestroySpeedPort implements DestroySpeedPort, Listener {
  private static final List<BiPredicate<PlayerRef, BlockStateRef>> HARVEST = new CopyOnWriteArrayList<>();

  static BukkitDestroySpeedPort install(Plugin plugin) {
    BukkitDestroySpeedPort port = new BukkitDestroySpeedPort();
    plugin.getServer().getPluginManager().registerEvents(port, plugin);
    return port;
  }

  void uninstall() {
    HandlerList.unregisterAll(this);
    HARVEST.clear();
  }

  @Override
  public Subscription onHarvestCheck(BiPredicate<PlayerRef, BlockStateRef> canHarvest) {
    if (canHarvest == null) {
      return Subscription.NONE;
    }
    HARVEST.add(canHarvest);
    return () -> HARVEST.remove(canHarvest);
  }

  /** Whether a harvest hook lets {@code player} harvest {@code block}, which their held item cannot. */
  static boolean allows(Player player, Block block) {
    if (HARVEST.isEmpty() || player.getGameMode() == GameMode.CREATIVE) {
      return false;
    }
    ItemStack held = player.getInventory().getItemInMainHand();
    if (block.isPreferredTool(held)) {
      return false;
    }
    PlayerRef breaker = BukkitRefs.player(player);
    BlockStateRef state = BukkitRefs.blockState(block.getBlockData());
    for (BiPredicate<PlayerRef, BlockStateRef> hook : HARVEST) {
      if (hook.test(breaker, state)) {
        return true;
      }
    }
    return false;
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(BlockBreakEvent event) {
    Block block = event.getBlock();
    Player player = event.getPlayer();
    if (!event.isDropItems() || !allows(player, block)) {
      return;
    }
    Collection<ItemStack> drops = block.getDrops(null, player);
    Location center = block.getLocation().add(0.5D, 0.5D, 0.5D);
    for (ItemStack drop : drops) {
      if (drop != null && !drop.getType().isAir()) {
        block.getWorld().dropItemNaturally(center, drop);
      }
    }
  }
}

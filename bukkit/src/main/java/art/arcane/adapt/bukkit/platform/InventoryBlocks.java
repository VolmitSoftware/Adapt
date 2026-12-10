package art.arcane.adapt.bukkit.platform;

import art.arcane.adapt.util.common.compat.PaperApi;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.DoubleChest;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The block an inventory belongs to. Spigot builds a 9-slot or hopper menu on a detached block entity at 0,0,0 of the
 * viewer's world, so its holder, and on both servers its location, name whatever container stands at the world origin.
 * A holder block counts only when its own inventory equals the open one; inventory equality compares the container
 * behind each wrapper. Adapt's own windows are also registered, since with nothing at the origin their location would
 * still read 0,0,0.
 */
public final class InventoryBlocks {
  private static final Set<Inventory> WINDOWS = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

  private InventoryBlocks() {
  }

  /** Marks {@code inventory} as a window of Adapt's own, held only as long as its owner keeps it. */
  public static void window(Inventory inventory) {
    WINDOWS.add(inventory);
  }

  /** The block holding {@code inventory}, the left half for double chests; null for windows, entities and virtual inventories. */
  public static Block block(Inventory inventory) {
    if (inventory == null || WINDOWS.contains(inventory)) {
      return null;
    }
    InventoryHolder holder = PaperApi.holder(inventory);
    if (!blockHeld(holder) || !inventory.equals(holder.getInventory())) {
      return null;
    }
    InventoryHolder block = holder instanceof DoubleChest chest ? PaperApi.leftSide(chest) : holder;
    return block instanceof BlockInventoryHolder blockHolder ? blockHolder.getBlock() : null;
  }

  /** Where {@code inventory} sits in the world; null for windows, detached menus and inventories with no place. */
  public static Location location(Inventory inventory) {
    if (inventory == null || WINDOWS.contains(inventory)) {
      return null;
    }
    InventoryHolder holder = PaperApi.holder(inventory);
    return blockHeld(holder) && !inventory.equals(holder.getInventory()) ? null : inventory.getLocation();
  }

  private static boolean blockHeld(InventoryHolder holder) {
    return holder instanceof BlockInventoryHolder || holder instanceof DoubleChest;
  }
}

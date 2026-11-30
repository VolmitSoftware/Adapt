package art.arcane.adapt.mod.feature.loader;

import art.arcane.adapt.platform.entity.InventoryRoom;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;

/**
 * Forge's player main-inventory item handler. Inventory mods replace it with their own, so its slot count and
 * simulated inserts give the real room, whatever the size.
 */
public final class LoaderInventory {
    private LoaderInventory() {
    }

    /** Items of {@code amount} the player's main item handler cannot take, or -1 when the player has none. */
    public static int remainingAfterAdd(ServerPlayer player, ItemStack stack, int amount, InventoryRoom room, long stamp) {
        IItemHandler handler = player.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElse(null);
        if (handler == null) {
            return -1;
        }
        return room.remaining(handler.getSlots(), amount, (int slot, int wanted) -> {
            ItemStack present = handler.getStackInSlot(slot);
            if (!present.isEmpty() && !ItemHandlerHelper.canItemStacksStack(present, stack)) {
                return 0;
            }
            return wanted - handler.insertItem(slot, stack.copyWithCount(wanted), true).getCount();
        }, stack.getItem(), stamp);
    }
}

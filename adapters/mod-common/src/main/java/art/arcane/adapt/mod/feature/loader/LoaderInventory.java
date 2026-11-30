package art.arcane.adapt.mod.feature.loader;

import art.arcane.adapt.platform.entity.InventoryRoom;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Loaders without a player item handler leave room checks to the vanilla container scan. */
public final class LoaderInventory {
    private LoaderInventory() {
    }

    /** Items of {@code amount} the loader's player item handler cannot take, or -1 when the loader has none. */
    public static int remainingAfterAdd(ServerPlayer player, ItemStack stack, int amount, InventoryRoom room, long stamp) {
        return -1;
    }
}

package art.arcane.adapt.mod.fidelity;

import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import java.util.List;

/** Fidelity calls whose vanilla signature differs between supported versions; overlays replace this class. */
public final class FidelityCompat {
    private static final String MENU_TAG = "AdaptMenu";

    private FidelityCompat() {
    }

    /** Sends the packet to every player tracking the entity, and to the entity itself when it is a player. */
    public static void sendToTracking(Entity entity, Packet<? super ClientGamePacketListener> packet) {
        if (entity.level() instanceof ServerLevel level) {
            level.getChunkSource().broadcastAndSend(entity, packet);
        }
    }

    public static void tickMap(MapItemSavedData data, Player player, ItemStack stack) {
        data.tickCarriedBy(player, stack);
    }

    public static float fenceMalus(Mob mob) {
        return mob.getPathfindingMalus(BlockPathTypes.FENCE);
    }

    public static void fenceMalus(Mob mob, float malus) {
        mob.setPathfindingMalus(BlockPathTypes.FENCE, malus);
    }

    /** Reads the slots a menu stored on the item into {@code slots}. */
    public static void readMenuSlots(ItemStack holder, NonNullList<ItemStack> slots) {
        CompoundTag tag = holder.getTagElement(MENU_TAG);
        if (tag != null) {
            ContainerHelper.loadAllItems(tag, slots);
        }
    }

    public static void writeMenuSlots(ItemStack holder, List<ItemStack> slots) {
        NonNullList<ItemStack> stored = NonNullList.withSize(slots.size(), ItemStack.EMPTY);
        for (int index = 0; index < slots.size(); index++) {
            stored.set(index, slots.get(index));
        }
        holder.removeTagKey(MENU_TAG);
        ContainerHelper.saveAllItems(holder.getOrCreateTagElement(MENU_TAG), stored, true);
    }
}

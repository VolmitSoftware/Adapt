package art.arcane.adapt.mod.fidelity;

import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import java.util.List;

/** Fidelity calls whose vanilla signature differs between supported versions; overlays replace this class. */
public final class FidelityCompat {
    private FidelityCompat() {
    }

    /** Sends the packet to every player tracking the entity, and to the entity itself when it is a player. */
    public static void sendToTracking(Entity entity, Packet<? super ClientGamePacketListener> packet) {
        if (entity.level() instanceof ServerLevel level) {
            level.getChunkSource().sendToTrackingPlayersAndSelf(entity, packet);
        }
    }

    public static void tickMap(MapItemSavedData data, Player player, ItemStack stack) {
        data.tickCarriedBy(player, stack, null);
    }

    public static float fenceMalus(Mob mob) {
        return mob.getPathfindingMalus(PathType.FENCE);
    }

    public static void fenceMalus(Mob mob, float malus) {
        mob.setPathfindingMalus(PathType.FENCE, malus);
    }

    /** Reads the slots a menu stored on the item into {@code slots}. */
    public static void readMenuSlots(ItemStack holder, NonNullList<ItemStack> slots) {
        ItemContainerContents contents = holder.get(DataComponents.CONTAINER);
        if (contents != null) {
            contents.copyInto(slots);
        }
    }

    public static void writeMenuSlots(ItemStack holder, List<ItemStack> slots) {
        holder.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(slots));
    }
}

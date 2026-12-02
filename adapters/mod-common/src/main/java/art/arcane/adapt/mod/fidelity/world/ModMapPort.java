package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.world.MapPort;
import art.arcane.adapt.mod.fidelity.FidelityCompat;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import java.util.Optional;

/** Filled maps from the vanilla map item, drawn once around the player so they open already showing the area. */
public final class ModMapPort implements MapPort {
    @Override
    public boolean available() {
        return true;
    }

    @Override
    public Optional<ItemRef> create(PlayerRef player, Loc center, int scale) {
        ServerPlayer handle = player == null ? null : ModRefs.player(player);
        ServerLevel level = center == null ? null : ModRefs.world(center.world());
        if (handle == null || level == null) {
            return Optional.empty();
        }
        byte clamped = (byte) Math.max(0, Math.min(4, scale));
        ItemStack map = MapItem.create(level, (int) Math.floor(center.x()), (int) Math.floor(center.z()), clamped,
            true, false);
        MapItemSavedData data = MapItem.getSavedData(map, level);
        if (data != null) {
            FidelityCompat.tickMap(data, handle, map);
            if (handle.level() == level) {
                ((MapItem) Items.FILLED_MAP).update(level, handle, data);
            }
        }
        return Optional.of(ModRefs.item(map));
    }
}

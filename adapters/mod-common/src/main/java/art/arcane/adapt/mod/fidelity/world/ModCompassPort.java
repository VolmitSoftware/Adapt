package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.world.CompassPort;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.LodestoneTracker;

import java.util.Optional;

/** Points a compass through an untracked lodestone target, so no lodestone block is needed. */
public final class ModCompassPort implements CompassPort {
    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean point(ItemRef compass, Loc target) {
        ItemStack stack = compass == null ? null : ModRefs.item(compass);
        ServerLevel level = target == null || target.world() == null ? null : ModRefs.world(target.world());
        if (stack == null || stack.isEmpty() || level == null) {
            return false;
        }
        BlockPos pos = BlockPos.containing(target.x(), target.y(), target.z());
        stack.set(DataComponents.LODESTONE_TRACKER, new LodestoneTracker(Optional.of(GlobalPos.of(level.dimension(),
            pos)), false));
        return true;
    }

    @Override
    public boolean clear(ItemRef compass) {
        ItemStack stack = compass == null ? null : ModRefs.item(compass);
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        stack.remove(DataComponents.LODESTONE_TRACKER);
        return true;
    }
}

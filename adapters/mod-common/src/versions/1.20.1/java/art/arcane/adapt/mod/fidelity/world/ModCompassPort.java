package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.world.CompassPort;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** Points a compass through untracked lodestone tags, so no lodestone block is needed. */
public final class ModCompassPort implements CompassPort {
    private static final String POS = "LodestonePos";
    private static final String DIMENSION = "LodestoneDimension";
    private static final String TRACKED = "LodestoneTracked";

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
        CompoundTag tag = stack.getOrCreateTag();
        tag.put(POS, NbtUtils.writeBlockPos(BlockPos.containing(target.x(), target.y(), target.z())));
        tag.putString(DIMENSION, level.dimension().location().toString());
        tag.putBoolean(TRACKED, false);
        return true;
    }

    @Override
    public boolean clear(ItemRef compass) {
        ItemStack stack = compass == null ? null : ModRefs.item(compass);
        CompoundTag tag = stack == null ? null : stack.getTag();
        if (tag == null) {
            return false;
        }
        tag.remove(POS);
        tag.remove(DIMENSION);
        tag.remove(TRACKED);
        return true;
    }
}

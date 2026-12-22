package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.world.FallingBlockPort;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockStateRef;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Falling blocks through vanilla's {@link FallingBlockEntity#fall}. That call writes the cell it starts in, so a spawn
 * only goes ahead in an air cell, where the write changes nothing, and with the state dried so no water is left behind.
 */
public final class ModFallingBlockPort implements FallingBlockPort {
    private static final float ANVIL_DAMAGE_PER_BLOCK = 2.0F;
    private static final int ANVIL_MAX_DAMAGE = 40;

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public EntityRef spawn(Loc at, BlockStateRef state, boolean dropItem, boolean hurtEntities) {
        ServerLevel level = at == null ? null : ModRefs.world(at.world());
        BlockState block = state == null ? null : ModRefs.state(state);
        if (level == null || block == null || block.isAir()) {
            return null;
        }
        BlockPos pos = BlockPos.containing(at.x(), at.y(), at.z());
        if (!level.isLoaded(pos) || !level.getBlockState(pos).isAir()) {
            return null;
        }
        BlockState dry = block.hasProperty(BlockStateProperties.WATERLOGGED)
            ? block.setValue(BlockStateProperties.WATERLOGGED, Boolean.FALSE) : block;
        FallingBlockEntity falling = FallingBlockEntity.fall(level, pos, dry);
        falling.dropItem = dropItem;
        if (hurtEntities) {
            falling.setHurtsEntities(ANVIL_DAMAGE_PER_BLOCK, ANVIL_MAX_DAMAGE);
        }
        return falling.isRemoved() ? null : ModRefs.entity(falling);
    }
}

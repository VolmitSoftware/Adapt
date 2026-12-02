package art.arcane.adapt.mod.registry.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/** The version-specific part of {@link AdaptBlock}: a block standing in for tinted glass stops light as it does. */
public abstract class AdaptBlockBase extends Block {
    private final boolean opaqueToLight;

    protected AdaptBlockBase(BlockBehaviour.Properties properties, boolean opaqueToLight) {
        super(properties);
        this.opaqueToLight = opaqueToLight;
    }

    @Override
    public int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        return opaqueToLight ? level.getMaxLightLevel() : super.getLightBlock(state, level, pos);
    }
}

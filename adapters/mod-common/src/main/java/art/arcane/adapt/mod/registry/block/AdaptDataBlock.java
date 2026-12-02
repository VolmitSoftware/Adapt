package art.arcane.adapt.mod.registry.block;

import art.arcane.adapt.api.declare.CustomBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/** A declared block whose definition has data, kept in an {@link AdaptBlockEntity}. */
public class AdaptDataBlock extends AdaptBlock implements EntityBlock {
    private BlockEntityType<AdaptBlockEntity> blockEntityType;

    protected AdaptDataBlock(CustomBlock.Definition<?> definition, BlockBehaviour.Properties properties) {
        super(definition, properties);
    }

    public BlockEntityType<AdaptBlockEntity> blockEntityType() {
        return blockEntityType;
    }

    public void blockEntityType(BlockEntityType<AdaptBlockEntity> type) {
        this.blockEntityType = type;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AdaptBlockEntity(blockEntityType, pos, state);
    }
}

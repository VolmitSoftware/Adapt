package art.arcane.adapt.mod.registry;

import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.ItemComponent;
import art.arcane.adapt.api.internal.DeclaredContent;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.mod.platform.data.NbtValues;
import art.arcane.adapt.mod.registry.block.AdaptBlock;
import art.arcane.adapt.mod.registry.block.AdaptBlockEntity;
import art.arcane.adapt.platform.data.DataCodec;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.world.BlockRef;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

import java.util.Optional;

/** Declared blocks and item components as registered blocks, block entities and data components. */
public final class ModDeclaredContent implements DeclaredContent {
    @Override
    public boolean registered() {
        return ModRegistries.registered();
    }

    @Override
    public <D> boolean placeBlock(CustomBlock.Definition<D> definition, BlockRef block, int lifetimeTicks) {
        AdaptBlock registered = ModContent.block(definition.id());
        ServerLevel level = level(block);
        if (registered == null || level == null) {
            return false;
        }
        BlockPos pos = ModRefs.pos(block.pos());
        if (!level.setBlock(pos, registered.defaultBlockState(), Block.UPDATE_ALL)) {
            return false;
        }
        if (lifetimeTicks > 0) {
            level.scheduleTick(pos, registered, lifetimeTicks);
        }
        return true;
    }

    @Override
    public boolean isBlock(CustomBlock.Definition<?> definition, BlockRef block) {
        return state(definition, block) != null;
    }

    @Override
    public boolean setBlockState(CustomBlock.Definition<?> definition, BlockRef block, String property, int value) {
        BlockState state = state(definition, block);
        if (state == null) {
            return false;
        }
        IntegerProperty integer = ((AdaptBlock) state.getBlock()).property(property);
        if (integer == null || !integer.getPossibleValues().contains(value)) {
            return false;
        }
        return level(block).setBlock(ModRefs.pos(block.pos()), state.setValue(integer, value), Block.UPDATE_ALL);
    }

    @Override
    public <D> Optional<D> readBlock(CustomBlock.Definition<D> definition, BlockRef block) {
        AdaptBlockEntity entity = blockEntity(definition, block);
        Optional<DataCodec<D>> codec = definition.codec();
        if (entity == null || codec.isEmpty() || entity.data() == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(codec.get().decode(NbtValues.fromTag(entity.data())));
    }

    @Override
    public <D> boolean writeBlock(CustomBlock.Definition<D> definition, BlockRef block, D data) {
        AdaptBlockEntity entity = blockEntity(definition, block);
        Optional<DataCodec<D>> codec = definition.codec();
        if (entity == null || codec.isEmpty()) {
            return false;
        }
        Tag tag = NbtValues.toTag(codec.get().encode(data));
        entity.data(tag);
        return true;
    }

    @Override
    public boolean removeBlock(CustomBlock.Definition<?> definition, BlockRef block) {
        if (state(definition, block) == null) {
            return false;
        }
        return level(block).setBlock(ModRefs.pos(block.pos()), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    @Override
    public <D> Optional<D> readComponent(ItemComponent.Definition<D> definition, ItemRef item) {
        return registered() ? ModComponents.read(definition, item) : Optional.empty();
    }

    @Override
    public <D> boolean writeComponent(ItemComponent.Definition<D> definition, ItemRef item, D data) {
        return registered() && ModComponents.write(definition, item, data);
    }

    @Override
    public boolean removeComponent(ItemComponent.Definition<?> definition, ItemRef item) {
        return registered() && ModComponents.remove(definition, item);
    }

    private static ServerLevel level(BlockRef block) {
        return ModRefs.world(block.world());
    }

    /** The state at {@code block} when it is the registered block of {@code definition}, else null. */
    private static BlockState state(CustomBlock.Definition<?> definition, BlockRef block) {
        AdaptBlock registered = ModContent.block(definition.id());
        ServerLevel level = level(block);
        if (registered == null || level == null) {
            return null;
        }
        BlockState state = level.getBlockState(ModRefs.pos(block.pos()));
        return state.is(registered) ? state : null;
    }

    private static AdaptBlockEntity blockEntity(CustomBlock.Definition<?> definition, BlockRef block) {
        if (state(definition, block) == null) {
            return null;
        }
        BlockEntity entity = level(block).getBlockEntity(ModRefs.pos(block.pos()));
        return entity instanceof AdaptBlockEntity adapt ? adapt : null;
    }
}

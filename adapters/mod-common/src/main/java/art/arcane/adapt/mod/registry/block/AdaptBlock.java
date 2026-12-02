package art.arcane.adapt.mod.registry.block;

import art.arcane.adapt.api.declare.CustomBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.Map;

/**
 * A declared block. Integer state properties come from the definition; a face-attached block also has a facing. A
 * scheduled tick removes the block, which is how a placement with a lifetime ends.
 */
public class AdaptBlock extends Block {
    private static final ThreadLocal<CustomBlock.Definition<?>> BUILDING = new ThreadLocal<>();

    private final CustomBlock.Definition<?> definition;

    protected AdaptBlock(CustomBlock.Definition<?> definition, BlockBehaviour.Properties properties) {
        super(properties);
        this.definition = definition;
    }

    /** The block for {@code definition}; one with block entity data when the definition has a codec. */
    public static AdaptBlock create(CustomBlock.Definition<?> definition, BlockBehaviour.Properties properties) {
        BUILDING.set(definition);
        try {
            return definition.codec().isPresent() ? new AdaptDataBlock(definition, properties) : new AdaptBlock(definition, properties);
        } finally {
            BUILDING.remove();
        }
    }

    /** Properties every declared block shares; the factory adds the id and collision. */
    public static BlockBehaviour.Properties properties(CustomBlock.Definition<?> definition) {
        BlockBehaviour.Properties properties = BlockBehaviour.Properties.of().noLootTable();
        int light = definition.light();
        if (light > 0) {
            properties.lightLevel((BlockState state) -> light);
        }
        if (definition.temporary() || definition.unbreakableByOthers()) {
            properties.strength(-1.0F, 3600000.0F);
        } else {
            properties.strength(1.5F, 6.0F);
        }
        if (definition.faceAttached() || !definition.collides()) {
            properties.noOcclusion();
        }
        return properties;
    }

    public CustomBlock.Definition<?> definition() {
        return definition;
    }

    /** The integer property of that name, or null. */
    public IntegerProperty property(String name) {
        Property<?> property = getStateDefinition().getProperty(name);
        return property instanceof IntegerProperty integer ? integer : null;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        CustomBlock.Definition<?> building = BUILDING.get();
        if (building == null) {
            return;
        }
        for (Map.Entry<String, Integer> state : building.states().entrySet()) {
            builder.add(IntegerProperty.create(state.getKey(), 0, state.getValue() - 1));
        }
        if (building.faceAttached()) {
            builder.add(BlockStateProperties.FACING);
        }
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = defaultBlockState();
        if (definition.faceAttached()) {
            Direction face = context.getClickedFace();
            return state.setValue(BlockStateProperties.FACING, face);
        }
        return state;
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockState(pos).is(this)) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }
}

package art.arcane.adapt.mod.registry.block;

import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.mod.platform.ModConversions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HalfTransparentBlock;
import net.minecraft.world.level.block.TintedGlassBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.Map;
import java.util.Optional;

/**
 * A declared block. Integer state properties come from the definition; a face-attached block also has a facing. A
 * scheduled tick removes the block, which is how a placement with a lifetime ends. Sound, occlusion and glass
 * behaviour follow the vanilla fallback block, so the block feels as it does where the fallback stands in for it.
 */
public class AdaptBlock extends AdaptBlockBase {
    private static final ThreadLocal<CustomBlock.Definition<?>> BUILDING = new ThreadLocal<>();

    private final CustomBlock.Definition<?> definition;
    private final boolean glass;

    protected AdaptBlock(CustomBlock.Definition<?> definition, BlockBehaviour.Properties properties) {
        super(properties, fallback(definition) instanceof TintedGlassBlock);
        this.definition = definition;
        this.glass = fallback(definition) instanceof HalfTransparentBlock;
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
        Block fallback = fallback(definition);
        if (fallback != null) {
            Optional<ResourceKey<BlockSoundSet>> sounds = fallback.defaultBlockState().getSounds();
            if (sounds.isPresent()) {
                properties.sound(sounds.get());
            } else {
                properties.noSound();
            }
        }
        if (fallback instanceof HalfTransparentBlock) {
            properties.isSuffocating((BlockState state, BlockGetter level, BlockPos pos) -> false)
                    .isRedstoneConductor((BlockState state, BlockGetter level, BlockPos pos) -> false);
        }
        int light = definition.light();
        if (light > 0) {
            properties.lightLevel((BlockState state) -> light);
        }
        if (definition.temporary() || definition.unbreakableByOthers()) {
            properties.strength(-1.0F, 3600000.0F);
        } else {
            properties.strength(1.5F, 6.0F);
        }
        boolean fallbackOccludes = fallback == null || fallback.defaultBlockState().canOcclude();
        if (definition.faceAttached() || !definition.collides() || !definition.occludes() || !fallbackOccludes) {
            properties.noOcclusion();
        }
        return properties;
    }

    /** The registered vanilla block the definition falls back to, or null. */
    public static Block fallback(CustomBlock.Definition<?> definition) {
        return BuiltInRegistries.BLOCK.getOptional(ModConversions.identifier(definition.fallbackBlock())).orElse(null);
    }

    /** Glass hides the faces it shares with the same block, as vanilla glass does. */
    @Override
    public boolean skipRendering(BlockState state, BlockState neighbor, Direction direction) {
        return (glass && neighbor.is(this)) || super.skipRendering(state, neighbor, direction);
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

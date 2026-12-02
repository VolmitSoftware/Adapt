package art.arcane.adapt.mod.fidelity.field;

import art.arcane.adapt.api.field.FieldSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Water and lava held out of a field: fluid blocks inside become air and waterlogged blocks dry, without neighbour
 * updates so nothing flows in at once. Each block's first state is kept and put back when the field closes.
 */
final class FluidDisplacement {
    static final double MAX_RADIUS = 24.0D;
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final int LOUD = Block.UPDATE_ALL;

    private final ServerLevel level;
    private final Map<BlockPos, BlockState> originals = new LinkedHashMap<>();

    FluidDisplacement(ServerLevel level) {
        this.level = level;
    }

    void clear(Vec3 center, FieldSpec.Shape shape, double radius, double height) {
        double reach = Math.min(radius, MAX_RADIUS);
        double[] bounds = FieldGeometry.bounds(shape, reach, height);
        int minX = (int) Math.floor(center.x - bounds[0]);
        int maxX = (int) Math.floor(center.x + bounds[0]);
        int minY = (int) Math.floor(center.y - bounds[1]);
        int maxY = (int) Math.floor(center.y + Math.min(bounds[2], MAX_RADIUS));
        int minZ = (int) Math.floor(center.z - bounds[0]);
        int maxZ = (int) Math.floor(center.z + bounds[0]);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = minY; y <= maxY; y++) {
                    at.set(x, y, z);
                    if (!FieldGeometry.contains(shape, reach, height, x + 0.5D - center.x, y + 0.5D - center.y,
                        z + 0.5D - center.z) || !level.isLoaded(at) || level.getFluidState(at).isEmpty()) {
                        continue;
                    }
                    BlockState state = level.getBlockState(at);
                    BlockState dry = dry(state);
                    if (dry == null) {
                        continue;
                    }
                    originals.putIfAbsent(at.immutable(), state);
                    level.setBlock(at, dry, QUIET);
                }
            }
        }
    }

    void restore() {
        for (Map.Entry<BlockPos, BlockState> entry : originals.entrySet()) {
            BlockPos pos = entry.getKey();
            if (!level.isLoaded(pos)) {
                continue;
            }
            BlockState now = level.getBlockState(pos);
            if (now.isAir() || now.equals(dry(entry.getValue()))) {
                level.setBlock(pos, entry.getValue(), LOUD);
            }
        }
        originals.clear();
    }

    private static BlockState dry(BlockState state) {
        if (state.getBlock() instanceof LiquidBlock || state.getBlock() instanceof BubbleColumnBlock) {
            return Blocks.AIR.defaultBlockState();
        }
        if (state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED)) {
            return state.setValue(BlockStateProperties.WATERLOGGED, false);
        }
        return null;
    }
}

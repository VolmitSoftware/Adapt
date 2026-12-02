package art.arcane.adapt.mod.fidelity.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;

/** Tells the blocks around a pulsed block, and theirs in turn, that its signal changed. */
final class RedstoneNotify {
    private RedstoneNotify() {
    }

    static void around(ServerLevel level, BlockPos pos) {
        Block block = level.getBlockState(pos).getBlock();
        level.updateNeighborsAt(pos, block, null);
        for (Direction direction : Direction.values()) {
            level.updateNeighborsAt(pos.relative(direction), block, null);
        }
    }
}

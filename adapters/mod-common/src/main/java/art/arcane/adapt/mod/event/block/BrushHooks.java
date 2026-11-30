package art.arcane.adapt.mod.event.block;

import art.arcane.adapt.mod.event.ModEvents;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.event.block.BlockBrushEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.BrushableBlock;
import net.minecraft.world.level.block.state.BlockState;

/** A player finishing a brush on a suspicious block, posted before the block turns plain and drops its find. */
public final class BrushHooks {
    private BrushHooks() {
    }

    /** True when a handler cancelled the finished brush of {@code brushed} at {@code pos}. */
    public static boolean brushed(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState brushed) {
        if (!ModEvents.listening(BlockBrushEvent.class)) {
            return false;
        }
        BlockState to = brushed.getBlock() instanceof BrushableBlock brushable ? brushable.getTurnsInto().defaultBlockState() : null;
        return ModEvents.post(new BlockBrushEvent(ModRefs.player(player), ModRefs.block(level, pos),
            to == null ? null : ModRefs.state(to))).isCancelled();
    }
}

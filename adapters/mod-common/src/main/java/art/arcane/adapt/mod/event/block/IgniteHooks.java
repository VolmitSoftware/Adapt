package art.arcane.adapt.mod.event.block;

import art.arcane.adapt.mod.event.ModEvents;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockIgniteEvent;
import art.arcane.adapt.platform.event.block.BlockSpreadEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Fire starting at a block and blocks spreading into a neighbour, posted as Bukkit posts them. */
public final class IgniteHooks {
    private IgniteHooks() {
    }

    /** True when a handler cancelled the fire about to start at {@code pos}. */
    public static boolean igniting(Level level, BlockPos pos, BlockIgniteEvent.Cause cause, @Nullable Entity igniter) {
        if (!(level instanceof ServerLevel server) || !ModEvents.listening(BlockIgniteEvent.class)) {
            return false;
        }
        PlayerRef player = igniter instanceof ServerPlayer serverPlayer ? ModRefs.player(serverPlayer) : null;
        return ModEvents.post(new BlockIgniteEvent(ModRefs.block(server, pos), cause, player,
            igniter == null ? null : ModRefs.entity(igniter))).isCancelled();
    }

    /**
     * Fire at {@code source} setting {@code state} at {@code pos}. A fire updating its own age is not a spread.
     * True when a handler cancelled either the ignite or the spread.
     */
    public static boolean fireSpreading(ServerLevel level, BlockPos pos, BlockPos source, BlockState state) {
        if (pos.equals(source)) {
            return false;
        }
        return igniting(level, pos, BlockIgniteEvent.Cause.SPREAD, null) || spreading(level, pos, source, state);
    }

    /** True when a handler cancelled {@code state} spreading from {@code source} into {@code pos}. */
    public static boolean spreading(ServerLevel level, BlockPos pos, BlockPos source, BlockState state) {
        if (!ModEvents.listening(BlockSpreadEvent.class)) {
            return false;
        }
        return ModEvents.post(new BlockSpreadEvent(ModRefs.block(level, pos), ModRefs.block(level, source),
            ModRefs.state(state))).isCancelled();
    }
}

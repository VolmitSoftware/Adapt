package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.world.RedstonePort;
import art.arcane.adapt.mod.platform.ModHosts;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.world.BlockRef;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/** Strong redstone pulses: the target block reads as a signal source of the given power until the pulse ends. */
public final class ModRedstonePort implements RedstonePort {
    public static final PulseTable PULSES = new PulseTable();
    private long tick;

    public ModRedstonePort() {
        ModHosts.onServerTick(this::tick);
        ModHosts.onServerStopping((MinecraftServer server) -> PULSES.clear());
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean pulse(BlockRef target, int power, int ticks) {
        ServerLevel level = target == null ? null : ModRefs.world(target.world());
        if (level == null || power <= 0 || ticks <= 0) {
            return false;
        }
        BlockPos pos = new BlockPos(target.pos().x(), target.pos().y(), target.pos().z());
        if (!level.isLoaded(pos)) {
            return false;
        }
        PULSES.put(level, pos.asLong(), power, tick + ticks);
        RedstoneNotify.around(level, pos);
        return true;
    }

    /** The extra signal a pulsed block gives, 0 when none; called from the block state signal hooks. */
    public static int signal(Object level, BlockPos pos) {
        return PULSES.isEmpty() ? 0 : PULSES.power(level, pos.asLong());
    }

    private void tick(MinecraftServer server) {
        tick++;
        if (PULSES.isEmpty()) {
            return;
        }
        for (PulseTable.Pulse ended : PULSES.expire(tick)) {
            if (ended.level() instanceof ServerLevel level) {
                RedstoneNotify.around(level, BlockPos.of(ended.pos()));
            }
        }
    }
}

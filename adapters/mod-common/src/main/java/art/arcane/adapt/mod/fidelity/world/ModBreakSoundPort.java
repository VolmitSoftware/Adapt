package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.world.BreakSoundPort;
import art.arcane.adapt.mod.platform.ModHosts;
import art.arcane.adapt.platform.entity.PlayerRef;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Silent block breaks. The break event carries both the sound and the particles, so a silenced breaker's event is
 * not broadcast; everyone else gets a burst of the block's particles in its place.
 */
public final class ModBreakSoundPort implements BreakSoundPort {
    public static final int BREAK_EVENT = 2001;
    private static final long FOREVER = Long.MAX_VALUE;
    private static final Map<UUID, Long> SILENCED = new ConcurrentHashMap<>();
    private static volatile long now;

    public ModBreakSoundPort() {
        ModHosts.onServerTick((MinecraftServer server) -> now++);
        ModHosts.onServerStopping((MinecraftServer server) -> SILENCED.clear());
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean silence(PlayerRef breaker, int ticks) {
        if (breaker == null) {
            return false;
        }
        SILENCED.put(breaker.uuid(), ticks > 0 ? now + ticks : FOREVER);
        return true;
    }

    @Override
    public void restore(PlayerRef breaker) {
        if (breaker != null) {
            SILENCED.remove(breaker.uuid());
        }
    }

    /** Whether the break event of this breaker goes unheard; called from the level event broadcast. */
    public static boolean silenced(UUID breaker) {
        if (SILENCED.isEmpty() || breaker == null) {
            return false;
        }
        Long until = SILENCED.get(breaker);
        if (until == null) {
            return false;
        }
        if (until <= now) {
            SILENCED.remove(breaker, until);
            return false;
        }
        return true;
    }

    /** The particles of a silenced break, for everyone near. */
    public static void particles(ServerLevel level, BlockPos pos, int stateId) {
        BlockState state = Block.stateById(stateId);
        if (state.isAir()) {
            return;
        }
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), pos.getX() + 0.5D,
            pos.getY() + 0.5D, pos.getZ() + 0.5D, 24, 0.25D, 0.25D, 0.25D, 0.05D);
    }
}

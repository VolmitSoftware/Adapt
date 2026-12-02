package art.arcane.adapt.mod.fidelity.viewer;

import art.arcane.adapt.api.viewer.ViewerBlockPort;
import art.arcane.adapt.mod.platform.ModHosts;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.world.BlockRef;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocks only some players see: everyone else gets air in block updates, sent again every few seconds so players who
 * arrive or reload the chunk see air too. A block that is not solid for others has no collision for any entity but
 * its viewers.
 */
public final class ModViewerBlockPort implements ViewerBlockPort {
    static final int RESEND_TICKS = 40;
    static final double RANGE = 96.0D;

    private static final Map<Long, Passage> PASSAGES = new ConcurrentHashMap<>();

    private final Map<Key, Set<UUID>> restricted = new LinkedHashMap<>();
    private long tick;

    private record Key(ServerLevel level, BlockPos pos) {
    }

    private record Passage(ServerLevel level, Set<UUID> viewers) {
    }

    public ModViewerBlockPort() {
        ModHosts.onServerTick(this::tick);
        ModHosts.onServerStopping((MinecraftServer server) -> {
            restricted.clear();
            PASSAGES.clear();
        });
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean restrict(BlockRef block, Collection<UUID> viewers) {
        return restrict(block, viewers, true);
    }

    @Override
    public boolean restrict(BlockRef block, Collection<UUID> viewers, boolean solidForOthers) {
        ServerLevel level = block == null ? null : ModRefs.world(block.world());
        if (level == null || viewers == null) {
            return false;
        }
        Key key = new Key(level, new BlockPos(block.pos().x(), block.pos().y(), block.pos().z()));
        if (level.getBlockState(key.pos()).isAir()) {
            return false;
        }
        Set<UUID> kept = Set.copyOf(viewers);
        restricted.put(key, kept);
        if (solidForOthers) {
            PASSAGES.remove(key.pos().asLong());
        } else {
            PASSAGES.put(key.pos().asLong(), new Passage(level, kept));
        }
        hide(key, kept);
        return true;
    }

    @Override
    public void release(BlockRef block) {
        ServerLevel level = block == null ? null : ModRefs.world(block.world());
        if (level == null) {
            return;
        }
        BlockPos pos = new BlockPos(block.pos().x(), block.pos().y(), block.pos().z());
        if (restricted.remove(new Key(level, pos)) != null) {
            PASSAGES.remove(pos.asLong());
            level.getChunkSource().blockChanged(pos);
        }
    }

    private void tick(MinecraftServer server) {
        tick++;
        if (restricted.isEmpty() || tick % RESEND_TICKS != 0) {
            return;
        }
        for (Map.Entry<Key, Set<UUID>> entry : new ArrayList<>(restricted.entrySet())) {
            Key key = entry.getKey();
            if (!key.level().isLoaded(key.pos()) || key.level().getBlockState(key.pos()).isAir()) {
                restricted.remove(key);
                PASSAGES.remove(key.pos().asLong());
                continue;
            }
            hide(key, entry.getValue());
        }
    }

    /** Whether {@code entity} walks through the block at {@code pos}; called from block collision shapes. */
    public static boolean passes(BlockGetter level, BlockPos pos, Entity entity) {
        if (PASSAGES.isEmpty() || entity == null) {
            return false;
        }
        Passage passage = PASSAGES.get(pos.asLong());
        return passage != null && passage.level() == entity.level() && !passage.viewers().contains(entity.getUUID())
            && (!(level instanceof ServerLevel) || level == passage.level());
    }

    private static void hide(Key key, Set<UUID> viewers) {
        ClientboundBlockUpdatePacket air = new ClientboundBlockUpdatePacket(key.pos(), Blocks.AIR.defaultBlockState());
        double x = key.pos().getX() + 0.5D;
        double y = key.pos().getY() + 0.5D;
        double z = key.pos().getZ() + 0.5D;
        for (ServerPlayer player : key.level().players()) {
            if (!viewers.contains(player.getUUID()) && player.distanceToSqr(x, y, z) <= RANGE * RANGE) {
                player.connection.send(air);
            }
        }
    }
}

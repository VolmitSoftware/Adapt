package art.arcane.adapt.mod.fidelity.viewer;

import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.engine.fx.MarkFrames;
import art.arcane.adapt.mod.platform.ModHosts;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/** Private outlines, lines and ghosts as mark frames; cracks as the vanilla block destruction packet. */
public final class ModMarkPort implements MarkPort {
    private static final int CLEAR_STAGE = -1;

    private final MarkFrames marks = MarkFrames.INSTANCE;
    private final Map<CrackKey, Crack> cracks = new LinkedHashMap<>();
    private long tick;

    private record CrackKey(String channel, String key, UUID viewer) {
    }

    private record Crack(ServerLevel level, BlockPos pos, int breaker, long until) {
    }

    public ModMarkPort() {
        ModHosts.onServerTick(this::tick);
        ModHosts.onServerStopping((MinecraftServer server) -> cracks.clear());
    }

    @Override
    public boolean renders(PlayerRef viewer) {
        return marks.renders(viewer);
    }

    @Override
    public boolean box(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size, MarkStyle style,
                       int durationTicks) {
        return marks.box(channel, key, viewer, minimum, size, style, durationTicks);
    }

    @Override
    public boolean area(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size, MarkStyle style,
                        int durationTicks) {
        return marks.area(channel, key, viewer, minimum, size, style, durationTicks);
    }

    @Override
    public boolean line(String channel, String key, PlayerRef viewer, Loc start, Loc end, MarkStyle style,
                        int durationTicks) {
        return marks.line(channel, key, viewer, start, end, style, durationTicks);
    }

    @Override
    public boolean solid(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size, BlockStateRef block,
                         int durationTicks) {
        return marks.solid(channel, key, viewer, minimum, size, block, durationTicks);
    }

    @Override
    public boolean ghost(String channel, String key, PlayerRef viewer, Loc location, BlockStateRef block,
                         MarkStyle style, int durationTicks) {
        return marks.ghost(channel, key, viewer, location, block, style, durationTicks);
    }

    @Override
    public boolean entity(String channel, String key, PlayerRef viewer, EntityRef entity, MarkStyle style,
                          int durationTicks) {
        return marks.entity(channel, key, viewer, entity, style, durationTicks);
    }

    @Override
    public boolean text(String channel, String key, PlayerRef viewer, Loc location, String text, MarkStyle style,
                        int durationTicks) {
        return marks.text(channel, key, viewer, location, text, style, durationTicks);
    }

    @Override
    public boolean entityText(String channel, String key, PlayerRef viewer, EntityRef entity, List<String> lines,
                              MarkStyle style, int durationTicks) {
        return marks.entityText(channel, key, viewer, entity, lines, style, durationTicks);
    }

    @Override
    public boolean healthBar(String channel, String key, PlayerRef viewer, EntityRef entity, double notch,
                             MarkStyle style, int durationTicks) {
        return marks.healthBar(channel, key, viewer, entity, notch, style, durationTicks);
    }

    @Override
    public boolean pointer(String channel, String key, PlayerRef viewer, Loc target, Pointer kind, MarkStyle style,
                           int durationTicks) {
        return marks.pointer(channel, key, viewer, target, kind, style, durationTicks);
    }

    @Override
    public boolean crack(String channel, String key, PlayerRef viewer, Loc block, int stage, int ticks) {
        ServerPlayer handle = viewer == null ? null : ModRefs.player(viewer);
        ServerLevel level = block == null ? null : ModRefs.world(block.world());
        if (channel == null || key == null || handle == null || level == null || handle.level() != level) {
            return false;
        }
        CrackKey id = new CrackKey(channel, key, viewer.uuid());
        BlockPos pos = BlockPos.containing(block.x(), block.y(), block.z());
        Crack previous = cracks.get(id);
        if (previous != null && (previous.level() != level || !previous.pos().equals(pos))) {
            send(id, previous, CLEAR_STAGE);
        }
        Crack crack = new Crack(level, pos, CrackIds.id(channel, key), ticks > 0 ? tick + ticks : Long.MAX_VALUE);
        cracks.put(id, crack);
        handle.connection.send(new ClientboundBlockDestructionPacket(crack.breaker(), pos,
            Math.max(0, Math.min(9, stage))));
        return true;
    }

    @Override
    public void clearViewer(String channel, UUID viewerId) {
        marks.clearViewer(channel, viewerId);
        clearCracks((CrackKey key) -> key.channel().equals(channel) && key.viewer().equals(viewerId));
    }

    @Override
    public void clearViewerKey(String channel, String key, UUID viewerId) {
        marks.clearViewerKey(channel, key, viewerId);
        clearCracks((CrackKey id) -> id.channel().equals(channel) && id.key().equals(key)
            && id.viewer().equals(viewerId));
    }

    @Override
    public void clearChannel(String channel) {
        marks.clearChannel(channel);
        clearCracks((CrackKey key) -> key.channel().equals(channel));
    }

    private void tick(MinecraftServer server) {
        tick++;
        if (!cracks.isEmpty()) {
            clearCracks((CrackKey key) -> cracks.get(key).until() <= tick);
        }
    }

    private void clearCracks(Predicate<CrackKey> which) {
        if (cracks.isEmpty()) {
            return;
        }
        for (Map.Entry<CrackKey, Crack> entry : new ArrayList<>(cracks.entrySet())) {
            if (which.test(entry.getKey())) {
                cracks.remove(entry.getKey());
                send(entry.getKey(), entry.getValue(), CLEAR_STAGE);
            }
        }
    }

    private static void send(CrackKey key, Crack crack, int stage) {
        ServerPlayer viewer = crack.level().getServer().getPlayerList().getPlayer(key.viewer());
        if (viewer != null && viewer.level() == crack.level()) {
            viewer.connection.send(new ClientboundBlockDestructionPacket(crack.breaker(), crack.pos(), stage));
        }
    }
}

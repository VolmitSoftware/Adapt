package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.world.Surface;
import art.arcane.adapt.api.world.SurfacePort;
import art.arcane.adapt.api.world.SurfaceSpec;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.fidelity.MotionFrame;
import art.arcane.adapt.mod.platform.ModHosts;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Per-player solid surfaces: synced to the client and honoured in the server's move checks. */
public final class ModSurfacePort implements SurfacePort {
    private final Map<UUID, Map<Id, ModSurface>> surfaces = new ConcurrentHashMap<>();
    private final Map<UUID, Level> levels = new ConcurrentHashMap<>();
    private long tick;

    public ModSurfacePort() {
        ModHosts.onServerTick(this::tick);
        ModHosts.onServerStopping((MinecraftServer server) -> {
            surfaces.clear();
            levels.clear();
            SurfaceTable.SERVER.clear();
        });
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public Optional<Surface> grant(PlayerRef player, SurfaceSpec spec) {
        Objects.requireNonNull(spec, "spec");
        ServerPlayer handle = player == null ? null : ModRefs.player(player);
        if (handle == null || handle.isRemoved() || !FidelityChannels.has(handle.getUUID(), FidelityProtocol.MOTION)) {
            return Optional.empty();
        }
        UUID id = handle.getUUID();
        ModSurface previous = held(id).get(spec.key());
        if (previous != null) {
            previous.active = false;
        }
        SurfaceTable.SERVER.put(id, spec.key(), spec.medium(), spec.reach(), List.of());
        long expires = spec.durationTicks() > 0 ? tick + spec.durationTicks() : Long.MAX_VALUE;
        ModSurface surface = new ModSurface(id, spec, expires, true);
        held(id).put(spec.key(), surface);
        levels.put(id, handle.level());
        surface.sync();
        return Optional.of(surface);
    }

    @Override
    public Optional<Surface> of(PlayerRef player, Id key) {
        if (player == null || key == null) {
            return Optional.empty();
        }
        Map<Id, ModSurface> held = surfaces.get(player.uuid());
        ModSurface surface = held == null ? null : held.get(key);
        return surface != null && surface.active ? Optional.of(surface) : Optional.empty();
    }

    @Override
    public Optional<Surface> grantEntity(EntityRef entity, SurfaceSpec spec) {
        Objects.requireNonNull(spec, "spec");
        if (entity instanceof PlayerRef player) {
            return grant(player, spec);
        }
        Entity handle = entity == null ? null : ModRefs.entity(entity);
        if (handle == null || handle.isRemoved() || !(handle.level() instanceof ServerLevel)) {
            return Optional.empty();
        }
        UUID id = handle.getUUID();
        ModSurface previous = held(id).get(spec.key());
        if (previous != null) {
            previous.active = false;
        }
        SurfaceTable.SERVER.put(id, spec.key(), spec.medium(), spec.reach(), List.of());
        long expires = spec.durationTicks() > 0 ? tick + spec.durationTicks() : Long.MAX_VALUE;
        ModSurface surface = new ModSurface(id, spec, expires, false);
        held(id).put(spec.key(), surface);
        levels.put(id, handle.level());
        return Optional.of(surface);
    }

    @Override
    public Optional<Surface> ofEntity(EntityRef entity, Id key) {
        if (entity == null || key == null) {
            return Optional.empty();
        }
        Map<Id, ModSurface> held = surfaces.get(entity.uuid());
        ModSurface surface = held == null ? null : held.get(key);
        return surface != null && surface.active ? Optional.of(surface) : Optional.empty();
    }

    private Map<Id, ModSurface> held(UUID player) {
        return surfaces.computeIfAbsent(player, (UUID ignored) -> new ConcurrentHashMap<>());
    }

    private void tick(MinecraftServer server) {
        tick++;
        if (surfaces.isEmpty()) {
            return;
        }
        for (UUID id : new ArrayList<>(surfaces.keySet())) {
            Entity owner = server.getPlayerList().getPlayer(id);
            if (owner == null && levels.get(id) instanceof ServerLevel level) {
                owner = level.getEntity(id);
            }
            if (owner == null || owner.isRemoved()) {
                surfaces.remove(id);
                levels.remove(id);
                SurfaceTable.SERVER.removeAll(id);
                continue;
            }
            boolean moved = levels.put(id, owner.level()) != owner.level();
            for (ModSurface surface : new ArrayList<>(held(id).values())) {
                if (tick >= surface.expires) {
                    surface.end();
                } else if (moved || surface.dirty) {
                    surface.sync();
                }
            }
        }
    }

    private final class ModSurface implements Surface {
        private final UUID player;
        private final SurfaceSpec spec;
        private final long expires;
        private final boolean synced;
        private volatile boolean active = true;
        private volatile boolean dirty;

        private ModSurface(UUID player, SurfaceSpec spec, long expires, boolean synced) {
            this.player = player;
            this.spec = spec;
            this.expires = expires;
            this.synced = synced;
        }

        @Override
        public Id key() {
            return spec.key();
        }

        @Override
        public boolean active() {
            return active;
        }

        @Override
        public void add(BlockPos cell) {
            if (active && cell != null && SurfaceTable.SERVER.addCell(player, spec.key(), cell)) {
                dirty = true;
            }
        }

        @Override
        public void remove(BlockPos cell) {
            if (active && cell != null && SurfaceTable.SERVER.removeCell(player, spec.key(), cell)) {
                dirty = true;
            }
        }

        @Override
        public void end() {
            if (!active) {
                return;
            }
            active = false;
            Map<Id, ModSurface> held = surfaces.get(player);
            if (held != null) {
                held.remove(spec.key(), this);
                if (held.isEmpty()) {
                    surfaces.remove(player, held);
                }
            }
            SurfaceTable.SERVER.remove(player, spec.key());
            if (synced) {
                FidelityChannels.send(player, new MotionFrame.SurfaceClear(spec.key()));
            }
        }

        private void sync() {
            dirty = false;
            if (!synced) {
                return;
            }
            SurfaceTable.Grant grant = SurfaceTable.SERVER.get(player, spec.key());
            List<BlockPos> cells = grant == null ? List.of() : grant.cellList();
            FidelityChannels.send(player, new MotionFrame.SurfaceSet(spec.key(), spec.medium().ordinal(),
                spec.reach(), cells));
        }
    }
}

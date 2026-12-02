package art.arcane.adapt.mod.fidelity.field;

import art.arcane.adapt.api.field.Anchor;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.mod.platform.ModHosts;
import art.arcane.adapt.mod.platform.ModPlatform;
import art.arcane.adapt.mod.platform.ModPlatformHost;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.mod.registry.entity.AdaptEffectAnchor;
import art.arcane.adapt.mod.registry.entity.AdaptEntityTypes;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Cue hosts as the effect anchor entity. A persistent anchor is saved with its chunk and files itself again when the
 * chunk loads, unless it was removed or replaced meanwhile. Times are overworld game ticks.
 */
public final class ModAnchorPort implements AnchorPort {
    private static ModAnchorPort active;

    private final AnchorBook<ModAnchor> book = new AnchorBook<>();
    private final Map<Id, List<Consumer<Anchor>>> loadListeners = new ConcurrentHashMap<>();
    private volatile MinecraftServer server;

    public ModAnchorPort() {
        active = this;
        ModHosts.onServerStarted((MinecraftServer started) -> server = started);
        ModHosts.onServerTick(this::tick);
        ModHosts.onServerStopping((MinecraftServer stopping) -> {
            book.clear();
            server = null;
        });
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public Optional<Anchor> place(Loc location, AnchorSpec spec) {
        Objects.requireNonNull(spec, "spec");
        ServerLevel level = location == null ? null : ModRefs.world(location.world());
        if (level == null) {
            return Optional.empty();
        }
        long now = now(level.getServer());
        long expires = spec.lifetimeTicks() > 0 ? now + spec.lifetimeTicks() : AnchorState.FOREVER;
        AnchorState state = new AnchorState(spec.channel(), spec.key(), spec.cue(), now, expires, spec.persistent(),
            AnchorState.encodeItem(serialize(spec.item())));
        AdaptEffectAnchor entity = new AdaptEffectAnchor(AdaptEntityTypes.EFFECT_ANCHOR, level);
        entity.setPos(location.x(), location.y(), location.z());
        entity.state(state);
        ModAnchor anchor = new ModAnchor(location, state, entity);
        ModAnchor replaced = book.put(spec.channel(), spec.key(), anchor, now, spec.lifetimeTicks());
        if (replaced != null) {
            replaced.retire();
        }
        level.addFreshEntity(entity);
        return Optional.of(anchor);
    }

    @Override
    public Optional<Anchor> find(Id channel, String key) {
        if (channel == null || key == null) {
            return Optional.empty();
        }
        ModAnchor anchor = book.get(channel, key);
        return anchor != null && anchor.active ? Optional.of(anchor) : Optional.empty();
    }

    @Override
    public List<Anchor> find(Id channel) {
        if (channel == null) {
            return List.of();
        }
        List<Anchor> found = new ArrayList<>();
        for (ModAnchor anchor : book.all()) {
            if (anchor.active && channel.equals(anchor.state.channel())) {
                found.add(anchor);
            }
        }
        return found;
    }

    @Override
    public Subscription onLoad(Id channel, Consumer<Anchor> listener) {
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(listener, "listener");
        List<Consumer<Anchor>> listeners = loadListeners.computeIfAbsent(channel,
            (Id ignored) -> new CopyOnWriteArrayList<>());
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }

    @Override
    public void removeAll(Id channel) {
        if (channel == null) {
            return;
        }
        for (ModAnchor anchor : book.removeAll(channel, clock())) {
            anchor.retire();
        }
    }

    /** Files an anchor that came back with its chunk; false when it must go. */
    public static boolean adopt(AdaptEffectAnchor entity) {
        ModAnchorPort port = active;
        AnchorState state = entity.state();
        if (port == null || state == null || !(entity.level() instanceof ServerLevel level)) {
            return false;
        }
        long now = now(level.getServer());
        if (state.expired(now)) {
            return false;
        }
        ModAnchor filed = port.book.get(state.channel(), state.key());
        if (filed != null) {
            if (filed.state.placedAt() != state.placedAt()) {
                return false;
            }
            boolean returned = filed.entity != entity;
            filed.rebind(entity);
            if (returned) {
                port.loaded(filed);
            }
            return true;
        }
        if (!port.book.admits(state.channel(), state.key(), state.placedAt())) {
            return false;
        }
        int lifetime = state.expiresAt() == AnchorState.FOREVER ? 0
            : (int) Math.max(1L, Math.min(Integer.MAX_VALUE, state.expiresAt() - now));
        ModAnchor anchor = port.new ModAnchor(Loc.of(ModRefs.world(level), ModRefs.vec(entity.position())), state,
            entity);
        port.book.put(state.channel(), state.key(), anchor, now, lifetime);
        port.loaded(anchor);
        return true;
    }

    /** Whether the anchor's time is up or it is no longer the one filed under its key. */
    public static boolean expired(AdaptEffectAnchor entity) {
        ModAnchorPort port = active;
        AnchorState state = entity.state();
        if (port == null || state == null || !(entity.level() instanceof ServerLevel level)) {
            return true;
        }
        if (state.expired(now(level.getServer()))) {
            return true;
        }
        ModAnchor filed = port.book.get(state.channel(), state.key());
        return filed == null || filed.entity != entity;
    }

    private void loaded(ModAnchor anchor) {
        List<Consumer<Anchor>> listeners = loadListeners.get(anchor.state.channel());
        if (listeners == null) {
            return;
        }
        for (Consumer<Anchor> listener : listeners) {
            try {
                listener.accept(anchor);
            } catch (RuntimeException failed) {
                ModPlatform.log().error("Anchor load listener failed for " + anchor.state.channel(), failed);
            }
        }
    }

    private void tick(MinecraftServer ticking) {
        server = ticking;
        if (book.isEmpty()) {
            return;
        }
        for (ModAnchor anchor : book.expire(now(ticking))) {
            anchor.retire();
        }
    }

    private static byte[] serialize(ItemRef item) {
        ModPlatformHost host = ModPlatform.host();
        if (item == null || item.isEmpty() || host == null) {
            return null;
        }
        try {
            return host.items().serialize(item);
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    private static ItemRef deserialize(byte[] data) {
        ModPlatformHost host = ModPlatform.host();
        if (data == null || host == null) {
            return null;
        }
        try {
            return host.items().deserialize(data);
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    private long clock() {
        MinecraftServer current = server;
        return current == null ? 0L : now(current);
    }

    private static long now(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    private final class ModAnchor implements Anchor {
        private final Loc location;
        private volatile AnchorState state;
        private volatile AdaptEffectAnchor entity;
        private volatile boolean active = true;

        private ModAnchor(Loc location, AnchorState state, AdaptEffectAnchor entity) {
            this.location = location;
            this.state = state;
            this.entity = entity;
        }

        @Override
        public Loc location() {
            return location;
        }

        @Override
        public boolean active() {
            return active;
        }

        @Override
        public String key() {
            return state.key();
        }

        @Override
        public Optional<ItemRef> item() {
            ItemRef item = deserialize(state.itemData());
            return item == null || item.isEmpty() ? Optional.empty() : Optional.of(item);
        }

        @Override
        public void update(FxArgs args) {
            state = state.withArgs(Objects.requireNonNull(args, "args"));
            AdaptEffectAnchor current = entity;
            if (current != null && !current.isRemoved()) {
                current.state(state);
            }
        }

        @Override
        public void remove() {
            if (active && book.remove(state.channel(), state.key(), this, clock())) {
                retire();
            }
        }

        private void rebind(AdaptEffectAnchor value) {
            entity = value;
            value.state(state);
        }

        private void retire() {
            active = false;
            AdaptEffectAnchor current = entity;
            if (current != null && !current.isRemoved()) {
                current.discard();
            }
        }
    }
}

package art.arcane.adapt.mod.fidelity.viewer;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.viewer.Concealment;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.mod.fidelity.world.WorldUiViewers;
import art.arcane.adapt.mod.platform.ModHosts;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.viewer.ViewerHost;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Static render layers for the viewers near the entity that it is not hidden from, or for the spec's own viewers.
 * An entity that turns invisible, veiled or spectating loses its layers for other viewers on that tick, and gets them
 * back on the tick it shows again. Every {@link #SWEEP_TICKS} ticks viewers who came near get the layers they miss,
 * viewers who left or whom the entity vanished from lose them, and a dead or removed entity's layers end.
 */
public final class ModLayerPort implements LayerPort {
    static final int SWEEP_TICKS = 40;

    private final LayerBook book = new LayerBook();
    private final Map<UUID, EntityRef> entities = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> concealed = new ConcurrentHashMap<>();
    private final AtomicLong ticks = new AtomicLong();

    public ModLayerPort() {
        ModHosts.onServerTick(this::tick);
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean show(EntityRef entity, LayerSpec spec) {
        if (entity == null || spec == null || !entity.isValid()) {
            return false;
        }
        FxFrame.Layer frame = new FxFrame.Layer(entity.entityId(), spec.layer(), spec.value(),
                spec.tint() == null ? FxFrame.NO_COLOR : spec.tint().packed(),
                spec.item() == null || spec.item().isEmpty() ? null : spec.item().type(), Math.max(0, spec.durationTicks()),
                LayerLook.of(spec.layer()));
        Set<UUID> only = new HashSet<>();
        for (PlayerRef viewer : spec.viewers()) {
            only.add(viewer.uuid());
        }
        Collection<PlayerRef> candidates = only.isEmpty() ? WorldUiViewers.near(entity, WorldUiViewers.RANGE)
                : spec.viewers().stream().filter(WorldUiViewers::draws).toList();
        List<LayerBook.Send> sends = book.show(entity.uuid(), frame, only, ticks.get(), viewers(entity, candidates));
        deliver(sends);
        entities.put(entity.uuid(), entity);
        concealed.put(entity.uuid(), Concealment.concealed(entity));
        return only.isEmpty() || sends.stream().anyMatch((LayerBook.Send send) -> send.frame() instanceof FxFrame.Layer);
    }

    @Override
    public boolean showing(EntityRef entity, Id layer) {
        return entity != null && layer != null && book.showing(entity.uuid(), layer, ticks.get());
    }

    @Override
    public void hide(EntityRef entity, Id layer) {
        if (entity != null && layer != null) {
            deliver(book.hide(entity.uuid(), layer));
        }
    }

    @Override
    public void hideAll(EntityRef entity) {
        if (entity != null) {
            deliver(book.hideAll(entity.uuid()));
            entities.remove(entity.uuid());
            concealed.remove(entity.uuid());
        }
    }

    private void tick(MinecraftServer server) {
        long now = ticks.incrementAndGet();
        if (entities.isEmpty()) {
            return;
        }
        boolean sweep = now % SWEEP_TICKS == 0L;
        for (Map.Entry<UUID, EntityRef> next : entities.entrySet()) {
            EntityRef entity = next.getValue();
            boolean alive = entity.isValid() && !entity.isDead();
            boolean hiding = alive && Concealment.concealed(entity);
            Boolean was = concealed.put(next.getKey(), hiding);
            if (!sweep && alive && was != null && was == hiding) {
                continue;
            }
            List<LayerBook.Viewer> near = alive ? viewers(entity, WorldUiViewers.near(entity, WorldUiViewers.RANGE))
                    : List.of();
            deliver(book.refresh(next.getKey(), alive, now, near));
            if (!book.holds(next.getKey())) {
                entities.remove(next.getKey(), entity);
                concealed.remove(next.getKey());
            }
        }
    }

    private static List<LayerBook.Viewer> viewers(EntityRef entity, Collection<PlayerRef> candidates) {
        ViewerHost host = AdaptApi.platform().viewers();
        List<LayerBook.Viewer> viewers = new ArrayList<>(candidates.size());
        for (PlayerRef viewer : candidates) {
            viewers.add(new LayerBook.Viewer(viewer.uuid(), Concealment.hiddenFrom(viewer, entity, host)));
        }
        return viewers;
    }

    private static void deliver(List<LayerBook.Send> sends) {
        for (LayerBook.Send send : sends) {
            FidelityChannels.send(send.viewer(), send.frame(), FxPriority.GAMEPLAY);
        }
    }
}

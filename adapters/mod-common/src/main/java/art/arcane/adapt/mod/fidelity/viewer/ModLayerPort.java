package art.arcane.adapt.mod.fidelity.viewer;

import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.mod.fidelity.world.WorldUiViewers;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Static render layers, synced to every client tracking the entity. */
public final class ModLayerPort implements LayerPort {
    private static final long NANOS_PER_TICK = 50_000_000L;

    private final Map<Key, Long> shown = new ConcurrentHashMap<>();

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean show(EntityRef entity, LayerSpec spec) {
        if (entity == null || spec == null || !entity.isValid()) {
            return false;
        }
        int ticks = Math.max(0, spec.durationTicks());
        FxFrame.Layer frame = new FxFrame.Layer(entity.entityId(), spec.layer(), spec.value(),
                spec.tint() == null ? FxFrame.NO_COLOR : spec.tint().packed(),
                spec.item() == null || spec.item().isEmpty() ? null : spec.item().type(), ticks,
                LayerLook.of(spec.layer()));
        if (!spec.viewers().isEmpty()) {
            boolean sent = false;
            for (PlayerRef viewer : spec.viewers()) {
                if (WorldUiViewers.draws(viewer)) {
                    FidelityChannels.send(viewer.uuid(), frame, FxPriority.GAMEPLAY);
                    sent = true;
                }
            }
            if (!sent) {
                return false;
            }
        } else {
            WorldUiViewers.send(entity.location(), WorldUiViewers.RANGE, frame, FxPriority.GAMEPLAY);
        }
        long now = System.nanoTime();
        shown.put(new Key(entity.uuid(), spec.layer()), ticks == 0 ? Long.MAX_VALUE : now + (ticks * NANOS_PER_TICK));
        shown.values().removeIf((Long expires) -> expires != Long.MAX_VALUE && now - expires > 0L);
        return true;
    }

    @Override
    public boolean showing(EntityRef entity, Id layer) {
        if (entity == null || layer == null) {
            return false;
        }
        Long expires = shown.get(new Key(entity.uuid(), layer));
        return expires != null && (expires == Long.MAX_VALUE || System.nanoTime() - expires <= 0L);
    }

    @Override
    public void hide(EntityRef entity, Id layer) {
        if (entity == null || layer == null || shown.remove(new Key(entity.uuid(), layer)) == null) {
            return;
        }
        WorldUiViewers.send(entity.location(), WorldUiViewers.RANGE, new FxFrame.LayerClear(entity.entityId(), layer),
                FxPriority.GAMEPLAY);
    }

    @Override
    public void hideAll(EntityRef entity) {
        if (entity == null) {
            return;
        }
        UUID id = entity.uuid();
        if (!shown.keySet().removeIf((Key key) -> key.entity().equals(id))) {
            return;
        }
        WorldUiViewers.send(entity.location(), WorldUiViewers.RANGE, new FxFrame.LayerClear(entity.entityId(), null),
                FxPriority.GAMEPLAY);
    }

    private record Key(UUID entity, Id layer) {
    }
}

package art.arcane.adapt.client.layer;

import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.value.Id;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Layers by entity network id, each expiring at its own time. */
final class LayerStore {
    static final int PER_ENTITY = 16;
    private static final long MILLIS_PER_TICK = 50L;

    private final Map<Integer, Map<Id, ClientLayer>> layers = new HashMap<>();

    synchronized void apply(FxFrame.Layer frame, long nowMillis) {
        long expires = frame.durationTicks() <= 0 ? Long.MAX_VALUE : nowMillis + (frame.durationTicks() * MILLIS_PER_TICK);
        Map<Id, ClientLayer> entity = layers.computeIfAbsent(frame.entityId(), (Integer id) -> new LinkedHashMap<>());
        entity.remove(frame.layer());
        if (entity.size() >= PER_ENTITY) {
            Id oldest = entity.keySet().iterator().next();
            entity.remove(oldest);
        }
        entity.put(frame.layer(), new ClientLayer(frame.layer(), frame.value(), frame.color(), frame.item(), expires,
                frame.look()));
    }

    synchronized void clear(int entityId, Id layer) {
        if (layer == null) {
            layers.remove(entityId);
            return;
        }
        Map<Id, ClientLayer> entity = layers.get(entityId);
        if (entity != null) {
            entity.remove(layer);
            if (entity.isEmpty()) {
                layers.remove(entityId);
            }
        }
    }

    synchronized void clearAll() {
        layers.clear();
    }

    synchronized List<ClientLayer> of(int entityId, long nowMillis) {
        Map<Id, ClientLayer> entity = layers.get(entityId);
        if (entity == null) {
            return List.of();
        }
        entity.values().removeIf((ClientLayer layer) -> layer.expiresAt() <= nowMillis);
        if (entity.isEmpty()) {
            layers.remove(entityId);
            return List.of();
        }
        return List.copyOf(entity.values());
    }

    synchronized boolean any() {
        return !layers.isEmpty();
    }
}

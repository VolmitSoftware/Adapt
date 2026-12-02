package art.arcane.adapt.mod.fidelity.viewer;

import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.viewer.NameplatePort;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.mod.fidelity.world.WorldUiViewers;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Nameplate frames to the chosen viewers only; hiding goes to whoever was last shown the plate. */
public final class ModNameplatePort implements NameplatePort {
    private final Map<Integer, Set<UUID>> shown = new ConcurrentHashMap<>();

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean show(EntityRef entity, String text, Collection<? extends PlayerRef> viewers, int ticks) {
        if (entity == null || !entity.isValid() || text == null || viewers == null) {
            return false;
        }
        FxFrame.Nameplate frame = new FxFrame.Nameplate(entity.entityId(), text, Math.max(0, ticks));
        Set<UUID> reached = ConcurrentHashMap.newKeySet();
        for (PlayerRef viewer : viewers) {
            if (WorldUiViewers.draws(viewer)) {
                FidelityChannels.send(viewer.uuid(), frame, FxPriority.GAMEPLAY);
                reached.add(viewer.uuid());
            }
        }
        Set<UUID> before = reached.isEmpty() ? shown.remove(entity.entityId()) : shown.put(entity.entityId(), reached);
        if (before != null) {
            before.removeAll(reached);
            hide(entity.entityId(), before);
        }
        return !reached.isEmpty();
    }

    @Override
    public void hide(EntityRef entity) {
        if (entity != null) {
            Set<UUID> viewers = shown.remove(entity.entityId());
            if (viewers != null) {
                hide(entity.entityId(), viewers);
            }
        }
    }

    private static void hide(int entityId, Set<UUID> viewers) {
        FxFrame.Nameplate frame = new FxFrame.Nameplate(entityId, null, 0);
        for (UUID viewer : viewers) {
            FidelityChannels.send(viewer, frame, FxPriority.GAMEPLAY);
        }
    }
}

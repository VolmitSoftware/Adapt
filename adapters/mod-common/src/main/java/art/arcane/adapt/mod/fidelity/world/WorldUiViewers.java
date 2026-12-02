package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.engine.fx.FxViewers;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;

/** Sends a world-UI frame to every nearby viewer whose client draws layers, waves and fly-ins. */
public final class WorldUiViewers {
    public static final double RANGE = FxViewers.MAX_CULL_RADIUS;

    private WorldUiViewers() {
    }

    public static boolean draws(PlayerRef viewer) {
        return viewer != null && viewer.isOnline() && FidelityChannels.has(viewer.uuid(), FidelityProtocol.WORLD_UI);
    }

    public static void send(Loc center, double radius, FxFrame frame, FxPriority priority) {
        if (center == null || center.world() == null || frame == null) {
            return;
        }
        double reach = Math.max(1.0D, Math.min(RANGE, radius));
        FxViewers.dispatch(center.world(), center.x(), center.y(), center.z(), reach, (PlayerRef viewer) -> {
            if (draws(viewer)) {
                FidelityChannels.send(viewer.uuid(), frame, priority);
            }
        });
    }
}

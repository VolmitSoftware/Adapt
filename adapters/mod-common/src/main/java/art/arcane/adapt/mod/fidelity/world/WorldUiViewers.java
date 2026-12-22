package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.viewer.Concealment;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.engine.fx.FxViewers;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.viewer.ViewerHost;

import java.util.ArrayList;
import java.util.List;

/**
 * Sends a world-UI frame to every nearby viewer whose client draws layers, waves and fly-ins. A frame about an entity
 * never reaches a viewer that entity is hidden from.
 */
public final class WorldUiViewers {
    public static final double RANGE = FxViewers.MAX_CULL_RADIUS;

    private WorldUiViewers() {
    }

    public static boolean draws(PlayerRef viewer) {
        return viewer != null && viewer.isOnline() && FidelityChannels.has(viewer.uuid(), FidelityProtocol.WORLD_UI);
    }

    /** A frame about a place, with no entity behind it. */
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

    /** A frame about {@code source}, sent round it to every viewer it is not hidden from. */
    public static void send(EntityRef source, double radius, FxFrame frame, FxPriority priority) {
        if (source == null || frame == null) {
            return;
        }
        Loc center = source.location();
        if (center == null || center.world() == null) {
            return;
        }
        double reach = Math.max(1.0D, Math.min(RANGE, radius));
        ViewerHost host = AdaptApi.platform().viewers();
        FxViewers.dispatch(center.world(), center.x(), center.y(), center.z(), reach, (PlayerRef viewer) -> {
            if (draws(viewer) && !Concealment.hiddenFrom(viewer, source, host)) {
                FidelityChannels.send(viewer.uuid(), frame, priority);
            }
        });
    }

    /** Players within {@code radius} of {@code source} whose clients draw world UI; read on the server thread. */
    public static List<PlayerRef> near(EntityRef source, double radius) {
        Loc center = source == null ? null : source.location();
        if (center == null || center.world() == null) {
            return List.of();
        }
        double reach = Math.min(RANGE, radius);
        double reachSquared = reach * reach;
        List<PlayerRef> near = new ArrayList<>();
        for (PlayerRef player : center.world().players()) {
            Loc at = player.location();
            double dx = at.x() - center.x();
            double dy = at.y() - center.y();
            double dz = at.z() - center.z();
            if ((dx * dx) + (dy * dy) + (dz * dz) <= reachSquared && draws(player)) {
                near.add(player);
            }
        }
        return near;
    }
}

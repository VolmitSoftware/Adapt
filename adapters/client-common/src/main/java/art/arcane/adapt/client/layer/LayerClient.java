package art.arcane.adapt.client.layer;

import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.wave.WaveClient;

import java.util.List;

/**
 * Static render layers on vanilla mobs and players. The fx channel hands {@link FxFrame.Layer} and
 * {@link FxFrame.LayerClear} frames to {@link #accept(FxFrame)}; entity render layers read {@link #layers(int)}. A
 * layer never moves limbs.
 */
public final class LayerClient {
    private static final LayerStore STORE = new LayerStore();

    private LayerClient() {
    }

    /** Called once at client construction, on every loader. */
    public static void init() {
        STORE.clearAll();
    }

    /** Takes a layer frame; false for any other frame. */
    public static boolean accept(FxFrame frame) {
        if (!(frame instanceof FxFrame.Layer) && !(frame instanceof FxFrame.LayerClear)) {
            return false;
        }
        WaveClient.syncLevel();
        if (frame instanceof FxFrame.Layer layer) {
            STORE.apply(layer, System.currentTimeMillis());
            return true;
        }
        if (frame instanceof FxFrame.LayerClear clear) {
            STORE.clear(clear.entityId(), clear.layer());
            return true;
        }
        return false;
    }

    /** The layers showing on the entity with this network id, oldest first. */
    public static List<ClientLayer> layers(int entityId) {
        return STORE.of(entityId, System.currentTimeMillis());
    }

    /** Drops every layer, as when the client leaves a server or changes world. */
    public static void reset() {
        STORE.clearAll();
    }
}

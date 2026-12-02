package art.arcane.adapt.client.wave;

import art.arcane.adapt.client.AdaptClient;
import art.arcane.adapt.client.layer.LayerClient;
import art.arcane.adapt.client.marks.MarkClient;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.screenfx.ScreenClient;

import java.util.List;

/**
 * Break waves, shockwaves and item fly-ins. The fx channel hands their frames to {@link #accept(FxFrame)}; the client
 * tick runs {@link #tick()}. The world-render hook draws {@link #rings()} as the ground ripple. Leaving a level drops
 * every mark, layer, screen effect and wave.
 */
public final class WaveClient {
    private static final WaveRuntime RUNTIME = new WaveRuntime();
    private static Object level;
    private static boolean ticking;

    private WaveClient() {
    }

    /** Called once at client construction, on every loader. */
    public static void init() {
        RUNTIME.clear(null);
        AdaptClient client = AdaptClient.instance();
        if (client != null && !ticking) {
            ticking = true;
            client.onTick(WaveClient::tick);
        }
    }

    /** Takes a break wave, shock or fly-in frame; false for any other frame. */
    public static boolean accept(FxFrame frame) {
        if (!(frame instanceof FxFrame.BreakWave) && !(frame instanceof FxFrame.Shock)
                && !(frame instanceof FxFrame.FlyIn)) {
            return false;
        }
        syncLevel();
        if (frame instanceof FxFrame.BreakWave wave) {
            RUNTIME.accept(wave);
            return true;
        }
        if (frame instanceof FxFrame.Shock shock) {
            RUNTIME.accept(shock);
            return true;
        }
        if (frame instanceof FxFrame.FlyIn flight) {
            RUNTIME.accept(flight);
            return true;
        }
        return false;
    }

    /** Advances everything one client tick; a world change drops what was running in the old one. */
    public static void tick() {
        MinecraftWaveWorld world = currentWorld();
        if (world != null) {
            RUNTIME.tick(world);
        }
    }

    /**
     * Drops every mark, layer, screen effect and wave once the client's level is not the one they arrived in. Each
     * frame handler calls it first, so frames for a new level are never dropped with the old.
     */
    public static void syncLevel() {
        currentWorld();
    }

    private static synchronized MinecraftWaveWorld currentWorld() {
        MinecraftWaveWorld world = MinecraftWaveWorld.current();
        Object now = world == null ? null : world.level();
        if (now != level) {
            level = now;
            MarkClient.reset();
            LayerClient.reset();
            ScreenClient.reset();
            RUNTIME.clear(null);
        }
        return world;
    }

    public static List<double[]> rings() {
        return RUNTIME.rings();
    }

    /** Drops every wave, as when the client leaves a server or changes world. */
    public static void reset() {
        RUNTIME.clear(MinecraftWaveWorld.current());
    }
}

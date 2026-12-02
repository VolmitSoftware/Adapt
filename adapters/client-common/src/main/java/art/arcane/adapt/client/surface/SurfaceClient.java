package art.arcane.adapt.client.surface;

import art.arcane.adapt.api.world.SurfaceSpec;
import art.arcane.adapt.client.protocol.fidelity.MotionFrame;
import art.arcane.adapt.mod.fidelity.world.SurfaceTable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/** Per-player solid surfaces added to the local collision shape. */
public final class SurfaceClient {
    private static final SurfaceSpec.Medium[] MEDIA = SurfaceSpec.Medium.values();

    private SurfaceClient() {
    }

    /** Called once at client construction, on every loader. */
    public static void init() {
        SurfaceTable.CLIENT.clear();
    }

    /** Applies a {@code SurfaceSet} frame: the surface replaces the one held under the same key. */
    public static void set(MotionFrame.SurfaceSet frame) {
        if (frame.medium() < 0 || frame.medium() >= MEDIA.length) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        SurfaceTable.CLIENT.bound(player.level());
        SurfaceTable.CLIENT.bind(player.level());
        SurfaceTable.CLIENT.put(player.getUUID(), frame.key(), MEDIA[frame.medium()], frame.reach(), frame.cells());
    }

    public static void clear(MotionFrame.SurfaceClear frame) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            SurfaceTable.CLIENT.remove(player.getUUID(), frame.key());
        }
    }

    /** Drops every surface; the connection closed. */
    public static void reset() {
        SurfaceTable.CLIENT.clear();
    }
}

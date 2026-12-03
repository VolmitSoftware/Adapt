package art.arcane.adapt.client.world;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;

/**
 * The world pass on lines with a feature collector: layers submit their meshes to the frame's collector the way the
 * level renderer submits its entities, on an untouched pose stack and from the camera state the frame was extracted with.
 */
public final class WorldSubmit {
    private static SubmitNodeCollector collector;
    private static CameraRenderState camera;

    private WorldSubmit() {
    }

    public static void render(SubmitNodeCollector features, CameraRenderState state) {
        float partialTick = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        collector = features;
        camera = state;
        try {
            WorldLayers.render(new WorldLayers.Frame(new PoseStack(), state.pos.x, state.pos.y, state.pos.z, partialTick));
        } finally {
            collector = null;
            camera = null;
        }
    }

    /** The collector of the frame being drawn, or null outside the world pass. */
    static SubmitNodeCollector collector() {
        return collector;
    }

    /** The camera state of the frame being drawn, or null outside the world pass. */
    static CameraRenderState camera() {
        return camera;
    }
}

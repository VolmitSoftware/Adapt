package art.arcane.adapt.client.world;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;

/**
 * The world pass on lines with a feature collector: layers draw while the level renderer collects the frame, on an
 * untouched pose stack and from the camera state the frame was extracted with.
 */
public final class WorldSubmit {
    private WorldSubmit() {
    }

    public static void render(SubmitNodeCollector features, CameraRenderState state) {
        float partialTick = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        WorldLayers.render(new WorldLayers.Frame(new PoseStack(), state.pos.x, state.pos.y, state.pos.z, partialTick));
    }
}

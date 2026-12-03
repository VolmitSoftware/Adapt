package art.arcane.adapt.client.world;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.phys.Vec3;

/** The world pass on lines with a feature collector: layers draw while the level renderer collects the frame. */
public final class WorldSubmit {
    private WorldSubmit() {
    }

    public static void render(SubmitNodeCollector features) {
        Minecraft minecraft = Minecraft.getInstance();
        Vec3 camera = minecraft.gameRenderer.getMainCamera().position();
        float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        WorldLayers.render(new WorldLayers.Frame(new PoseStack(), camera.x, camera.y, camera.z, partialTick));
    }
}

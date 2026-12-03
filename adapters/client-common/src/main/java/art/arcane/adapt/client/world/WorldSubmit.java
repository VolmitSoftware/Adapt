package art.arcane.adapt.client.world;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.phys.Vec3;

/** The world pass on lines with a feature collector: layers submit their meshes to the frame's collector. */
public final class WorldSubmit {
    private static SubmitNodeCollector collector;

    private WorldSubmit() {
    }

    public static void render(SubmitNodeCollector features) {
        Minecraft minecraft = Minecraft.getInstance();
        Vec3 camera = minecraft.gameRenderer.mainCamera().position();
        float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        collector = features;
        try {
            WorldLayers.render(new WorldLayers.Frame(new PoseStack(), camera.x, camera.y, camera.z, partialTick));
        } finally {
            collector = null;
        }
    }

    /** The collector of the frame being drawn, or null outside the world pass. */
    static SubmitNodeCollector collector() {
        return collector;
    }
}

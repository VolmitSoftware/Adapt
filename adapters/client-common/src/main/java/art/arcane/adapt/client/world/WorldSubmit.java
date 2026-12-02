package art.arcane.adapt.client.world;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.phys.Vec3;

/**
 * The world pass on lines that draw through gizmos: layers add theirs while the level renderer collects the frame's
 * gizmos, and their meshes go to the frame's feature collector.
 */
public final class WorldSubmit {
    private static SubmitNodeCollector collector;

    private WorldSubmit() {
    }

    public static void render(LevelRenderer renderer, SubmitNodeCollector features) {
        Minecraft minecraft = Minecraft.getInstance();
        Vec3 camera = minecraft.gameRenderer.mainCamera().position();
        float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        collector = features;
        try (Gizmos.TemporaryCollection ignored = renderer.collectPerFrameRenderThreadGizmos()) {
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

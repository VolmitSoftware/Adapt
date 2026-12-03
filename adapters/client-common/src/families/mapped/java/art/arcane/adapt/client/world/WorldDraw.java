package art.arcane.adapt.client.world;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

import java.util.List;

/**
 * Draws world meshes, line ribbons among them, as unlit translucent entity geometry on the level's pose stack. Each
 * batch is placed the way an entity is: the pose moves from the camera to the batch's origin.
 */
final class WorldDraw {
    private static final int FULL_BRIGHT = 0xF000F0;
    private static final float DEFAULT_FOCAL = 1.4281480F;

    private WorldDraw() {
    }

    static void meshes(WorldLayers.Frame frame, List<WorldMeshes.Batch> batches) {
        if (batches.isEmpty()) {
            return;
        }
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        PoseStack poseStack = frame.poseStack();
        for (WorldMeshes.Batch batch : batches) {
            poseStack.pushPose();
            poseStack.translate(batch.originX() - frame.cameraX(), batch.originY() - frame.cameraY(),
                    batch.originZ() - frame.cameraZ());
            PoseStack.Pose pose = poseStack.last();
            RenderType type = RenderType.entityTranslucentEmissive(
                    ResourceLocation.fromNamespaceAndPath(batch.texture().namespace(), batch.texture().path()));
            VertexConsumer buffer = buffers.getBuffer(type);
            float[] vertices = batch.vertices();
            int[] colors = batch.colors();
            for (int index = 0; index < colors.length; index++) {
                int at = index * WorldMeshes.STRIDE;
                buffer.addVertex(pose, vertices[at], vertices[at + 1], vertices[at + 2]).setColor(colors[index])
                        .setUv(vertices[at + 3], vertices[at + 4]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT)
                        .setNormal(pose, 0.0F, 1.0F, 0.0F);
            }
            buffers.endBatch(type);
            poseStack.popPose();
        }
    }

    /** The main camera's look, and the world pass's projection, which line ribbons size their width by. */
    static LineRibbons.View view() {
        Minecraft minecraft = Minecraft.getInstance();
        Vector3f forward = minecraft.gameRenderer.getMainCamera().getLookVector();
        float focal = RenderSystem.getProjectionMatrix().m11();
        double pixel = 2.0D / ((focal > 1.0E-6F ? focal : DEFAULT_FOCAL) * Math.max(1, minecraft.getWindow().getHeight()));
        return new LineRibbons.View(forward.x(), forward.y(), forward.z(), pixel);
    }
}

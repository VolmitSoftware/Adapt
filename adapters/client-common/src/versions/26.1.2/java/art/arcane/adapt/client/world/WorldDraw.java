package art.arcane.adapt.client.world;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.joml.Vector3fc;

import java.util.List;

/**
 * Draws world meshes, line ribbons among them, as unlit translucent entity geometry through the frame's buffers. Each
 * batch is placed the way an entity is: the pose moves from the camera to the batch's origin.
 */
final class WorldDraw {
    private static final int FULL_BRIGHT = 0xF000F0;

    private WorldDraw() {
    }

    /** The main camera's look and field of view, which line ribbons size their width by. */
    static LineRibbons.View view() {
        Minecraft minecraft = Minecraft.getInstance();
        Camera camera = minecraft.gameRenderer.getMainCamera();
        Vector3fc forward = camera.forwardVector();
        return LineRibbons.View.of(forward.x(), forward.y(), forward.z(), camera.getFov(), minecraft.getWindow().getHeight());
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
            RenderType type = RenderTypes.entityTranslucentEmissive(
                    Identifier.fromNamespaceAndPath(batch.texture().namespace(), batch.texture().path()));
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
}

package art.arcane.adapt.client.world;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * Draws world meshes, line ribbons among them, as full-bright translucent entity geometry of the frame being collected. Each
 * batch is submitted the way the entity dispatcher submits an entity: the pose moves from the camera to the batch's
 * origin, and the vertices are placed round it.
 */
final class WorldDraw {
    private static final int FULL_BRIGHT = 0xF000F0;

    private WorldDraw() {
    }

    /** The look and projection of the frame's camera state, which line ribbons size their width by. */
    static LineRibbons.View view() {
        CameraRenderState camera = WorldSubmit.camera();
        int height = Minecraft.getInstance().getWindow().getHeight();
        return LineRibbons.View.ofFocal(-camera.viewRotationMatrix.m02(), -camera.viewRotationMatrix.m12(),
                -camera.viewRotationMatrix.m22(), camera.projectionMatrix.m11(), height);
    }

    static void meshes(WorldLayers.Frame frame, List<WorldMeshes.Batch> batches) {
        SubmitNodeCollector collector = WorldSubmit.collector();
        if (collector == null) {
            return;
        }
        PoseStack poseStack = frame.poseStack();
        for (WorldMeshes.Batch batch : batches) {
            Identifier texture = Identifier.fromNamespaceAndPath(batch.texture().namespace(), batch.texture().path());
            poseStack.pushPose();
            poseStack.translate(batch.originX() - frame.cameraX(), batch.originY() - frame.cameraY(),
                    batch.originZ() - frame.cameraZ());
            // The emissive overlay pass leaves depth untouched. Sky compositing can then erase a floating surface.
            collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(texture),
                    (PoseStack.Pose pose, VertexConsumer buffer) -> fill(pose, buffer, batch));
            poseStack.popPose();
        }
    }

    static void fill(PoseStack.Pose pose, VertexConsumer buffer, WorldMeshes.Batch batch) {
        float[] vertices = batch.vertices();
        int[] colors = batch.colors();
        for (int index = 0; index < colors.length; index++) {
            int at = index * WorldMeshes.STRIDE;
            buffer.addVertex(pose, vertices[at], vertices[at + 1], vertices[at + 2]).setColor(colors[index])
                    .setUv(vertices[at + 3], vertices[at + 4]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT)
                    .setNormal(pose, 0.0F, 1.0F, 0.0F);
        }
    }
}

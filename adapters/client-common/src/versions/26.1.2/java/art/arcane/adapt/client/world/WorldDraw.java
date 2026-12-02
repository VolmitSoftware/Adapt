package art.arcane.adapt.client.world;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Draws world line segments as depth-tested gizmos of the frame being collected, an eighth value setting the width, and
 * world meshes as unlit translucent entity geometry through the frame's buffers.
 */
final class WorldDraw {
    private static final float LINE_WIDTH = 2.0F;
    private static final int FULL_BRIGHT = 0xF000F0;

    private WorldDraw() {
    }

    static void lines(WorldLayers.Frame frame, List<double[]> lines) {
        for (double[] line : lines) {
            Gizmos.line(new Vec3(line[0], line[1], line[2]), new Vec3(line[3], line[4], line[5]), (int) (long) line[6],
                    line.length > 7 ? (float) line[7] : LINE_WIDTH);
        }
    }

    static void meshes(WorldLayers.Frame frame, List<WorldMeshes.Batch> batches) {
        if (batches.isEmpty()) {
            return;
        }
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        PoseStack.Pose pose = frame.poseStack().last();
        for (WorldMeshes.Batch batch : batches) {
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
        }
    }
}

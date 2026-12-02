package art.arcane.adapt.client.world;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** Draws world line segments through the vanilla lines buffer and world meshes as unlit translucent entity geometry, in camera space. */
final class WorldDraw {
    private static final int FULL_BRIGHT = 0xF000F0;

    private WorldDraw() {
    }

    static void meshes(WorldLayers.Frame frame, List<WorldMeshes.Batch> batches) {
        if (batches.isEmpty()) {
            return;
        }
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        PoseStack.Pose pose = frame.poseStack().last();
        for (WorldMeshes.Batch batch : batches) {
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
        }
    }

    static void lines(WorldLayers.Frame frame, List<double[]> lines) {
        if (lines.isEmpty()) {
            return;
        }
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        draw(frame, lines, buffers.getBuffer(RenderType.lines()));
        buffers.endBatch(RenderType.lines());
    }

    private static void draw(WorldLayers.Frame frame, List<double[]> lines, VertexConsumer consumer) {
        PoseStack.Pose last = frame.poseStack().last();
        for (double[] line : lines) {
            float x1 = (float) (line[0] - frame.cameraX());
            float y1 = (float) (line[1] - frame.cameraY());
            float z1 = (float) (line[2] - frame.cameraZ());
            float x2 = (float) (line[3] - frame.cameraX());
            float y2 = (float) (line[4] - frame.cameraY());
            float z2 = (float) (line[5] - frame.cameraZ());
            float length = (float) Math.sqrt((x2 - x1) * (x2 - x1) + (y2 - y1) * (y2 - y1) + (z2 - z1) * (z2 - z1));
            if (length < 1.0E-6F) {
                continue;
            }
            float nx = (x2 - x1) / length;
            float ny = (y2 - y1) / length;
            float nz = (z2 - z1) / length;
            int argb = (int) (long) line[6];
            consumer.addVertex(last, x1, y1, z1).setColor(argb).setNormal(last, nx, ny, nz);
            consumer.addVertex(last, x2, y2, z2).setColor(argb).setNormal(last, nx, ny, nz);
        }
    }
}

package art.arcane.adapt.client.world;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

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
        Matrix4f matrix = frame.poseStack().last().pose();
        Matrix3f normal = frame.poseStack().last().normal();
        for (WorldMeshes.Batch batch : batches) {
            RenderType type = RenderType.entityTranslucentEmissive(new ResourceLocation(batch.texture().namespace(), batch.texture().path()));
            VertexConsumer buffer = buffers.getBuffer(type);
            float[] vertices = batch.vertices();
            int[] colors = batch.colors();
            for (int index = 0; index < colors.length; index++) {
                int at = index * WorldMeshes.STRIDE;
                int argb = colors[index];
                buffer.vertex(matrix, vertices[at], vertices[at + 1], vertices[at + 2])
                        .color((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF, (argb >>> 24) & 0xFF)
                        .uv(vertices[at + 3], vertices[at + 4]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(FULL_BRIGHT)
                        .normal(normal, 0.0F, 1.0F, 0.0F).endVertex();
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
        Matrix4f matrix = frame.poseStack().last().pose();
        Matrix3f normal = frame.poseStack().last().normal();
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
            int a = (argb >>> 24) & 0xFF;
            int r = (argb >> 16) & 0xFF;
            int g = (argb >> 8) & 0xFF;
            int b = argb & 0xFF;
            consumer.vertex(matrix, x1, y1, z1).color(r, g, b, a).normal(normal, nx, ny, nz).endVertex();
            consumer.vertex(matrix, x2, y2, z2).color(r, g, b, a).normal(normal, nx, ny, nz).endVertex();
        }
    }
}

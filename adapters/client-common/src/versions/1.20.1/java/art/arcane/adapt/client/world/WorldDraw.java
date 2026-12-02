package art.arcane.adapt.client.world;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.List;

/** Draws world line segments through the vanilla lines buffer in camera space, depth-tested. */
final class WorldDraw {
    private WorldDraw() {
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

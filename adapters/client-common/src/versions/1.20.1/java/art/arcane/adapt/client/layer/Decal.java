package art.arcane.adapt.client.layer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** A small two-sided textured square in the pose's XY plane. */
final class Decal {
    private Decal() {
    }

    static void draw(PoseStack pose, VertexConsumer consumer, int light, float half) {
        Matrix4f matrix = pose.last().pose();
        Matrix3f normal = pose.last().normal();
        float[][] corners = {{-half, -half, 1.0F, 1.0F}, {half, -half, 0.0F, 1.0F}, {half, half, 0.0F, 0.0F},
                {-half, half, 1.0F, 0.0F}};
        for (int pass = 0; pass < 2; pass++) {
            for (int corner = 0; corner < 4; corner++) {
                float[] c = corners[pass == 0 ? corner : 3 - corner];
                consumer.vertex(matrix, c[0], c[1], 0.0F).color(255, 255, 255, 255).uv(c[2], c[3])
                        .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                        .normal(normal, 0.0F, 0.0F, pass == 0 ? -1.0F : 1.0F).endVertex();
            }
        }
    }
}

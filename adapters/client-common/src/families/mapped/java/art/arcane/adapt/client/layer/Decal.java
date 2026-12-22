package art.arcane.adapt.client.layer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** A two-sided textured square in the pose's XY plane, tinted by an ARGB colour. */
final class Decal {
    private Decal() {
    }

    static void draw(PoseStack pose, VertexConsumer consumer, int light, float half, int color) {
        PoseStack.Pose at = pose.last();
        float[][] corners = {{-half, -half, 1.0F, 1.0F}, {half, -half, 0.0F, 1.0F}, {half, half, 0.0F, 0.0F},
                {-half, half, 1.0F, 0.0F}};
        for (int pass = 0; pass < 2; pass++) {
            for (int corner = 0; corner < 4; corner++) {
                float[] c = corners[pass == 0 ? corner : 3 - corner];
                consumer.addVertex(at, c[0], c[1], 0.0F).setColor(color).setUv(c[2], c[3])
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(at, 0.0F, 0.0F, pass == 0 ? -1.0F : 1.0F);
            }
        }
    }
}

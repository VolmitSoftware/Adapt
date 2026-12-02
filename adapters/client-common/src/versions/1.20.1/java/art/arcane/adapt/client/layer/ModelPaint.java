package art.arcane.adapt.client.layer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** Draws a model again in one packed ARGB colour. */
final class ModelPaint {
    private ModelPaint() {
    }

    static void paint(EntityModel<?> model, PoseStack pose, VertexConsumer consumer, int light, int color) {
        model.renderToBuffer(pose, consumer, light, OverlayTexture.NO_OVERLAY, ((color >> 16) & 0xFF) / 255.0F,
                ((color >> 8) & 0xFF) / 255.0F, (color & 0xFF) / 255.0F, ((color >>> 24) & 0xFF) / 255.0F);
    }
}

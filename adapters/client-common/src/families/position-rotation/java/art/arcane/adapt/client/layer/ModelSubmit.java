package art.arcane.adapt.client.layer;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** Submits a model again in one packed ARGB colour. */
final class ModelSubmit {
    private ModelSubmit() {
    }

    @SuppressWarnings("unchecked")
    static void submit(EntityModel<?> model, LivingEntityRenderState state, PoseStack pose,
                       SubmitNodeCollector collector, RenderType type, int color) {
        EntityModel<? super LivingEntityRenderState> typed = (EntityModel<? super LivingEntityRenderState>) model;
        collector.order(1).submitModel(typed, state, pose, type, state.lightCoords, OverlayTexture.NO_OVERLAY, color,
                (net.minecraft.client.renderer.texture.TextureAtlasSprite) null, 0, null);
    }
}

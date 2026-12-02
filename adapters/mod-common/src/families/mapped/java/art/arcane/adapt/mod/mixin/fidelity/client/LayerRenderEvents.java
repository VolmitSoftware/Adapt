package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.layer.LayerRender;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws Adapt layers on every living entity: shells on the model, then carried items and pips. */
@Mixin(LivingEntityRenderer.class)
public abstract class LayerRenderEvents<T extends LivingEntity, M extends EntityModel<T>> {
    @Shadow
    protected M model;

    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V"), require = 0)
    private void adapt$renderShells(T entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers,
                                    int light, CallbackInfo callback) {
        LayerRender.renderShells(entity, partialTick, model, pose, buffers, light);
    }

    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("TAIL"), require = 0)
    private void adapt$renderAttached(T entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers,
                                      int light, CallbackInfo callback) {
        LayerRender.renderAttached(entity, partialTick, pose, buffers, light);
    }
}

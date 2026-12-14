package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.layer.EntityTweenClient;
import art.arcane.adapt.client.layer.HeadMask;
import art.arcane.adapt.client.layer.LayerRender;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws Adapt layers on every living entity: shells on the model, then carried items and pips; eases tweened scales. */
@Mixin(LivingEntityRenderer.class)
public abstract class LayerRenderEvents<T extends LivingEntity, S extends LivingEntityRenderState, M extends EntityModel<? super S>> {
    @Shadow
    protected M model;

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
            at = @At("TAIL"), require = 0)
    private void adapt$extractLayers(T entity, S state, float partialTick, CallbackInfo callback) {
        state.scale = EntityTweenClient.scale(entity.getId(), state.scale, partialTick);
        LayerRender.extract(entity, state);
        HeadMask.extract(entity, state);
    }

    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V"), require = 0)
    private void adapt$submitShells(S state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera,
                                    CallbackInfo callback) {
        LayerRender.submitShells(model, state, pose, collector);
    }

    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("TAIL"), require = 0)
    private void adapt$submitAttached(S state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera,
                                      CallbackInfo callback) {
        LayerRender.submitAttached(state, pose, collector, camera);
    }
}

package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.layer.LayerRender;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the local player's skin layers (hand wraps and the like) over the first-person arm vanilla just drew. */
@Mixin(AvatarRenderer.class)
public abstract class SkinArmEvents {
    @Inject(method = {
            "submitHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Lnet/minecraft/client/model/geom/ModelPart;Z)V",
            "renderHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Lnet/minecraft/client/model/geom/ModelPart;Z)V"},
            at = @At("TAIL"), require = 0)
    private void adapt$submitArmSkins(PoseStack pose, SubmitNodeCollector collector, int light, Identifier skin, ModelPart arm,
                                      boolean sleeve, CallbackInfo callback) {
        PlayerModel model = (PlayerModel) ((AvatarRenderer<?>) (Object) this).getModel();
        LayerRender.submitArm(arm, arm == model.rightArm, pose, collector, light);
    }
}

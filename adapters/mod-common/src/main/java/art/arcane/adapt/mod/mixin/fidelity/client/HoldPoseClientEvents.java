package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.entity.DecoyStandIns;
import art.arcane.adapt.client.hold.HoldClient;
import art.arcane.adapt.mod.registry.entity.AdaptHoldAnchor;
import art.arcane.adapt.mod.registry.entity.AdaptThrownBlock;
import art.arcane.adapt.mod.registry.entity.AdaptThrownItem;
import art.arcane.adapt.mod.registry.entity.DecoyLook;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vanilla poses: a holder raises its main arm, a held or thrown-carried player is not drawn sitting, and a scarecrow
 * decoy holds both arms out.
 */
@Mixin(AvatarRenderer.class)
public abstract class HoldPoseClientEvents {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL"), require = 0)
    private void adapt$holdPose(Avatar entity, AvatarRenderState state, float partialTick, CallbackInfo callback) {
        if (HoldClient.bracesArms(entity.getId())) {
            state.rightArmPose = HumanoidModel.ArmPose.CROSSBOW_HOLD;
            state.leftArmPose = HumanoidModel.ArmPose.CROSSBOW_HOLD;
        } else if (HoldClient.raisesArm(entity.getId())) {
            if (entity.getMainArm() == HumanoidArm.RIGHT) {
                state.rightArmPose = HumanoidModel.ArmPose.THROW_TRIDENT;
            } else {
                state.leftArmPose = HumanoidModel.ArmPose.THROW_TRIDENT;
            }
        }
        if (entity.getId() < 0 && DecoyLook.pose(DecoyStandIns.lookOf(entity.getId())) == DecoyLook.SCARECROW) {
            state.rightArmPose = HumanoidModel.ArmPose.CROSSBOW_HOLD;
            state.leftArmPose = HumanoidModel.ArmPose.CROSSBOW_HOLD;
        }
        if (entity.getVehicle() instanceof AdaptHoldAnchor || entity.getVehicle() instanceof AdaptThrownItem
                || entity.getVehicle() instanceof AdaptThrownBlock) {
            state.isPassenger = false;
        }
    }
}

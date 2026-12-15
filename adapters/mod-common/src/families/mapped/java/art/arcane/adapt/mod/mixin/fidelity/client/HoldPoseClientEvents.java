package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.hold.HoldClient;
import art.arcane.adapt.mod.registry.entity.AdaptHoldAnchor;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Vanilla poses for holds: a holder raises its main arm, and a held player is not drawn sitting on the anchor. */
@Mixin(HumanoidModel.class)
public abstract class HoldPoseClientEvents<T extends LivingEntity> {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"), require = 0)
    private void adapt$holdPose(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float headYaw, float headPitch,
                                CallbackInfo callback) {
        HumanoidModel<?> model = (HumanoidModel<?>) (Object) this;
        if (HoldClient.bracesArms(entity.getId())) {
            model.rightArmPose = HumanoidModel.ArmPose.CROSSBOW_HOLD;
            model.leftArmPose = HumanoidModel.ArmPose.CROSSBOW_HOLD;
        } else if (HoldClient.raisesArm(entity.getId())) {
            if (entity.getMainArm() == HumanoidArm.RIGHT) {
                model.rightArmPose = HumanoidModel.ArmPose.THROW_SPEAR;
            } else {
                model.leftArmPose = HumanoidModel.ArmPose.THROW_SPEAR;
            }
        }
        if (entity.getVehicle() instanceof AdaptHoldAnchor) {
            model.riding = false;
        }
    }
}

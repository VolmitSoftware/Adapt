package art.arcane.adapt.mod.mixin.fidelity;

import art.arcane.adapt.mod.fidelity.state.PlayerStates;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Item use speed and swing speed windows of players, on the server and the client alike. */
@Mixin(LivingEntity.class)
public abstract class PlayerPaceEvents {
    @Shadow
    protected int useItemRemaining;

    @Inject(method = "updateUsingItem(Lnet/minecraft/world/item/ItemStack;)V", at = @At("HEAD"), require = 0)
    private void adapt$paceUse(ItemStack stack, CallbackInfo callback) {
        int steps = PlayerStates.useSteps((LivingEntity) (Object) this, stack);
        if (steps != 0) {
            useItemRemaining = PlayerStates.remaining(useItemRemaining, steps);
        }
    }

    @Inject(method = "getCurrentSwingDuration()I", at = @At("RETURN"), cancellable = true, require = 0)
    private void adapt$paceSwing(CallbackInfoReturnable<Integer> callback) {
        int duration = callback.getReturnValueI();
        int paced = PlayerStates.swingDuration((LivingEntity) (Object) this, duration);
        if (paced != duration) {
            callback.setReturnValue(paced);
        }
    }
}

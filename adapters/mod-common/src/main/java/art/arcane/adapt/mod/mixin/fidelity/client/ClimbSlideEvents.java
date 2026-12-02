package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.mod.fidelity.motion.ClimbSlide;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Lowers vanilla's climbable fall cap to the speed a sliding kernel allowed, so the descent is the body's own move.
 * Sneaking still holds the player still, because vanilla zeroes the capped fall afterwards.
 */
@Mixin(LivingEntity.class)
public abstract class ClimbSlideEvents {
    @ModifyArg(method = "handleOnClimbable", at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(DD)D"), index = 1)
    private double adapt$slide(double cap) {
        double limit = ClimbSlide.limit((LivingEntity) (Object) this);
        return limit > 0.0D ? Math.min(cap, -limit) : cap;
    }
}

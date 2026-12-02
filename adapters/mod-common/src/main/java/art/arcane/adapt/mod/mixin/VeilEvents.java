package art.arcane.adapt.mod.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The registered veil effect is a true hide: its holder is invisible to players and seen by mobs as if it wore nothing,
 * as vanilla invisibility without armour.
 */
@Mixin(LivingEntity.class)
public abstract class VeilEvents {
    @Unique
    private static final String VEIL = "effect.adapt.veil";
    @Unique
    private static final double VEILED_VISIBILITY = 0.07D;

    @Inject(method = "updateInvisibilityStatus", at = @At("TAIL"))
    private void adapt$veilHides(CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (adapt$veiled(self)) {
            self.setInvisible(true);
        }
    }

    @ModifyReturnValue(method = "getVisibilityPercent", at = @At("RETURN"))
    private double adapt$veilVisibility(double original) {
        return adapt$veiled((LivingEntity) (Object) this) ? Math.min(original, VEILED_VISIBILITY) : original;
    }

    @Unique
    private static boolean adapt$veiled(LivingEntity entity) {
        for (MobEffectInstance effect : entity.getActiveEffects()) {
            if (VEIL.equals(effect.getDescriptionId())) {
                return true;
            }
        }
        return false;
    }
}

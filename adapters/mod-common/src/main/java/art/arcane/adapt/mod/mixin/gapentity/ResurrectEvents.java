package art.arcane.adapt.mod.mixin.gapentity;

import art.arcane.adapt.mod.event.entity.EntityLifeHooks;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A totem of undying about to save its holder. Cancelled: the totem is kept and the entity dies. */
@Mixin(LivingEntity.class)
public abstract class ResurrectEvents {
    @Inject(method = "checkTotemDeathProtection", at = @At("HEAD"), cancellable = true)
    private void adapt$resurrecting(DamageSource source, CallbackInfoReturnable<Boolean> callback) {
        if (EntityLifeHooks.resurrecting((LivingEntity) (Object) this)) {
            callback.setReturnValue(false);
        }
    }
}

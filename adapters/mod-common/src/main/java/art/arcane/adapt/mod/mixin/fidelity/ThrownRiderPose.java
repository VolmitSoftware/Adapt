package art.arcane.adapt.mod.mixin.fidelity;

import art.arcane.adapt.mod.registry.entity.AdaptThrownBlock;
import art.arcane.adapt.mod.registry.entity.AdaptThrownItem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A rider carried by a thrown item or block is drawn in the riptide spin on clients; the server never sees it. */
@Mixin(LivingEntity.class)
public abstract class ThrownRiderPose {
    @Inject(method = "isAutoSpinAttack", at = @At("HEAD"), cancellable = true)
    private void adapt$thrownRiderSpins(CallbackInfoReturnable<Boolean> callback) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self.level() instanceof ServerLevel) {
            return;
        }
        Entity vehicle = self.getVehicle();
        if (vehicle instanceof AdaptThrownItem || vehicle instanceof AdaptThrownBlock) {
            callback.setReturnValue(true);
        }
    }
}

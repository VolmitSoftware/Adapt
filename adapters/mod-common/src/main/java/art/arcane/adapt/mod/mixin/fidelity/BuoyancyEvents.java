package art.arcane.adapt.mod.mixin.fidelity;

import art.arcane.adapt.mod.fidelity.world.ModBuoyancyPort;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** An entity floating on lava through the buoyancy port does not catch fire or burn. */
@Mixin(Entity.class)
public abstract class BuoyancyEvents {
    @Inject(method = "fireImmune", at = @At("HEAD"), cancellable = true)
    private void adapt$floatsOnLava(CallbackInfoReturnable<Boolean> callback) {
        if (ModBuoyancyPort.lavaProof((Entity) (Object) this)) {
            callback.setReturnValue(true);
        }
    }
}

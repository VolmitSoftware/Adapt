package art.arcane.adapt.mod.mixin.fidelity;

import art.arcane.adapt.mod.fidelity.world.ModTimePort;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Skips or repeats the natural tick of a scaled entity. */
@Mixin(ServerLevel.class)
public abstract class TickScaleServerEvents {
    @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
    private void adapt$scaleTick(Entity entity, CallbackInfo callback) {
        if (ModTimePort.tickEntity((ServerLevel) (Object) this, entity)) {
            callback.cancel();
        }
    }
}

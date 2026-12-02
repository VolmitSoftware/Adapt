package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.time.TimeClient;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Paces a scaled entity's client ticks, and so its animation, to the server's scale. */
@Mixin(ClientLevel.class)
public abstract class TickScaleClientEvents {
    @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
    private void adapt$scaleTick(Entity entity, CallbackInfo callback) {
        if (TimeClient.tickEntity((ClientLevel) (Object) this, entity)) {
            callback.cancel();
        }
    }
}

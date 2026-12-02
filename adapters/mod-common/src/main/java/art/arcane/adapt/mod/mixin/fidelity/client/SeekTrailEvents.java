package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.world.SeekTrails;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A steered arrow carrying the seek trail is drawn as its streak alone, so its model is skipped on this client. */
@Mixin(Entity.class)
public abstract class SeekTrailEvents {
    @Inject(method = "shouldRender(DDD)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void adapt$streakOnly(double x, double y, double z, CallbackInfoReturnable<Boolean> callback) {
        if (SeekTrails.hides(((Entity) (Object) this).getId())) {
            callback.setReturnValue(false);
        }
    }
}

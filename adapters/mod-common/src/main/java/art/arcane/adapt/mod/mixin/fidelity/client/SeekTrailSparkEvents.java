package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.world.SeekTrails;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A steered arrow drawn as its streak sheds no critical sparks on this client; the server still deals the crit. */
@Mixin(AbstractArrow.class)
public abstract class SeekTrailSparkEvents {
    @Inject(method = "isCritArrow", at = @At("HEAD"), cancellable = true, require = 0)
    private void adapt$streakOnly(CallbackInfoReturnable<Boolean> callback) {
        Entity self = (Entity) (Object) this;
        if (self.level() instanceof ClientLevel && SeekTrails.hides(self.getId())) {
            callback.setReturnValue(false);
        }
    }
}

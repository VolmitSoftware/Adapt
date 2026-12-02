package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.player.ClientStateClient;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Skips the hurt camera tilt while the local player's hurt tilt window is open. */
@Mixin(GameRenderer.class)
public abstract class HurtTiltEvents {
    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true, require = 0)
    private void adapt$hurtTilt(CallbackInfo callback) {
        if (ClientStateClient.suppressesHurtTilt()) {
            callback.cancel();
        }
    }
}

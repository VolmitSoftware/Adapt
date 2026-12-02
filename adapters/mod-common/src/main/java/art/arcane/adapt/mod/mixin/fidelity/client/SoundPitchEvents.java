package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.player.ClientStateClient;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lowers the pitch of world sounds that start while the local player's sound pitch window is open. */
@Mixin(SoundEngine.class)
public abstract class SoundPitchEvents {
    @Inject(method = "calculatePitch", at = @At("RETURN"), cancellable = true, require = 0)
    private void adapt$soundPitch(SoundInstance sound, CallbackInfoReturnable<Float> callback) {
        float factor = ClientStateClient.soundPitch(sound.getSource().name());
        if (factor != 1.0F) {
            callback.setReturnValue(Math.max(0.25F, callback.getReturnValueF() * factor));
        }
    }
}

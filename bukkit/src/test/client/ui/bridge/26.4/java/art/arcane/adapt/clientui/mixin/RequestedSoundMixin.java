package art.arcane.adapt.clientui.mixin;

import art.arcane.adapt.clientui.Recorder;
import art.arcane.adapt.clientui.TakeEvidence;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundManager.class)
public abstract class RequestedSoundMixin {
    // Record the request before the silent driver's volume check.
    @Inject(method = "play", at = @At("HEAD"))
    private void adaptUiRequested(SoundInstance sound, CallbackInfoReturnable<SoundEngine.PlayResult> callback) {
        Recorder.effect("sound", sound.getIdentifier().toString());
        TakeEvidence.add("sound", sound.getIdentifier().toString(), 1);
    }
}

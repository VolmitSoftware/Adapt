package art.arcane.adapt.clientui.mixin;

import art.arcane.adapt.clientui.Recorder;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Records every vanilla toast for the probes, then drops it: no advancement, recipe or system toast reaches a frame. */
@Mixin(ToastManager.class)
public abstract class ToastMixin {
    @Inject(method = "addToast(Lnet/minecraft/client/gui/components/toasts/Toast;)V", at = @At("HEAD"), cancellable = true)
    private void adaptUiRecordToast(Toast toast, CallbackInfo callback) {
        Recorder.toast(toast);
        callback.cancel();
    }
}

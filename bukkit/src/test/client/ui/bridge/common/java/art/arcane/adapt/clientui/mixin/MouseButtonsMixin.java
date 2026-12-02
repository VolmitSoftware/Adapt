package art.arcane.adapt.clientui.mixin;

import art.arcane.adapt.clientui.Gameplay;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Reports held synthetic mouse buttons as physically pressed, so code that reads the buttons past the key table sees them. */
@Mixin(MouseHandler.class)
public abstract class MouseButtonsMixin {
    @Inject(method = "isLeftPressed()Z", at = @At("HEAD"), cancellable = true)
    private void adaptUiLeft(CallbackInfoReturnable<Boolean> callback) {
        if (Gameplay.mouseDown(0)) {
            callback.setReturnValue(true);
        }
    }

    @Inject(method = "isRightPressed()Z", at = @At("HEAD"), cancellable = true)
    private void adaptUiRight(CallbackInfoReturnable<Boolean> callback) {
        if (Gameplay.mouseDown(1)) {
            callback.setReturnValue(true);
        }
    }

    @Inject(method = "isMiddlePressed()Z", at = @At("HEAD"), cancellable = true)
    private void adaptUiMiddle(CallbackInfoReturnable<Boolean> callback) {
        if (Gameplay.mouseDown(2)) {
            callback.setReturnValue(true);
        }
    }
}

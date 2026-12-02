package art.arcane.adapt.fabric.client.mixin;

import art.arcane.adapt.fabric.client.FabricKeyMappings;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hands a key press with a held modifier to the binding chorded on it before vanilla sees it, keeps every binding's mapping
 * out of the vanilla key table, and keeps Controls from drawing followed bindings and chords as conflicts.
 */
@Mixin(KeyMapping.class)
public abstract class KeyMappingShiftMixin {
    @Inject(method = "click", at = @At("HEAD"), cancellable = true)
    private static void adapt$claimChordPress(InputConstants.Key key, CallbackInfo callback) {
        if (FabricKeyMappings.claim(key)) {
            callback.cancel();
        }
    }

    @Inject(method = "registerMapping", at = @At("HEAD"), cancellable = true)
    private void adapt$keepChordOutOfTable(InputConstants.Key key, CallbackInfo callback) {
        KeyMapping self = (KeyMapping) (Object) this;
        if (FabricKeyMappings.keepOut(self)) {
            callback.cancel();
        }
    }

    @Inject(method = "same", at = @At("HEAD"), cancellable = true)
    private void adapt$chordDiffersFromPlainKey(KeyMapping other, CallbackInfoReturnable<Boolean> callback) {
        KeyMapping self = (KeyMapping) (Object) this;
        if (FabricKeyMappings.distinct(self, other)) {
            callback.setReturnValue(false);
        }
    }
}

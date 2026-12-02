package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.glint.GlintClient;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Forces the glint on or off for equipment the server set a glint on. */
@Mixin(ItemStack.class)
public abstract class GlintEvents {
    @Inject(method = "hasFoil", at = @At("HEAD"), cancellable = true, require = 0)
    private void adapt$glint(CallbackInfoReturnable<Boolean> callback) {
        Boolean forced = GlintClient.foil((ItemStack) (Object) this);
        if (forced != null) {
            callback.setReturnValue(forced);
        }
    }
}

package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.fx.VeilSelf;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The veiled player is not invisible to themselves, so vanilla draws their own body faded. */
@Mixin(Entity.class)
public abstract class VeilSelfEvents {
    @Inject(method = "isInvisibleTo", at = @At("HEAD"), cancellable = true, require = 0)
    private void adapt$seeOwnVeil(Player viewer, CallbackInfoReturnable<Boolean> callback) {
        if ((Object) this == viewer && VeilSelf.shows(viewer)) {
            callback.setReturnValue(false);
        }
    }
}

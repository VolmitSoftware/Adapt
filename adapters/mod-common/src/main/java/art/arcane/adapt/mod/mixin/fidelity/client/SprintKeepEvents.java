package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.player.ClientStateClient;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps the local player sprinting through an item use while its keep-sprint window is open. */
@Mixin(LivingEntity.class)
public abstract class SprintKeepEvents {
    @Inject(method = "setSprinting", at = @At("HEAD"), cancellable = true, require = 0)
    private void adapt$keepSprint(boolean sprinting, CallbackInfo callback) {
        if (!sprinting && (Object) this instanceof LocalPlayer player && player.isSprinting()
                && ClientStateClient.keepsSprint(player)) {
            callback.cancel();
        }
    }
}

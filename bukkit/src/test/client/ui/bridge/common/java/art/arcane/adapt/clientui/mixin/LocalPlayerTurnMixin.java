package art.arcane.adapt.clientui.mixin;

import art.arcane.adapt.clientui.Gameplay;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The level copies the old rotation just before this tick, so a step set here interpolates across the next frames. */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerTurnMixin {
    @Inject(method = "tick()V", at = @At("HEAD"))
    private void adaptUiTurn(CallbackInfo callback) {
        Gameplay.turn((LocalPlayer) (Object) this);
    }
}

package art.arcane.adapt.clientui.mixin;

import art.arcane.adapt.clientui.Gameplay;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Applies the view and pointer before every frame, the way the game applies mouse input once per frame. */
@Mixin(Minecraft.class)
public abstract class FrameInputMixin {
    @Inject(method = "renderFrame(Z)V", at = @At("HEAD"))
    private void adaptUiFrameInput(boolean advanceGameTime, CallbackInfo callback) {
        Minecraft client = (Minecraft) (Object) this;
        Gameplay.frame(client, client.getDeltaTracker().getGameTimeDeltaPartialTick(true));
    }
}

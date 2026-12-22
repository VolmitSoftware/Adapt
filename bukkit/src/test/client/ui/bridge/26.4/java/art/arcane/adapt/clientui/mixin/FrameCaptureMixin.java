package art.arcane.adapt.clientui.mixin;

import art.arcane.adapt.clientui.Footage;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hands the render loop to Footage while a take records, and copies each finished frame before its command submit. */
@Mixin(Minecraft.class)
public abstract class FrameCaptureMixin {
    @Redirect(method = "runTick(Z)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;renderFrame(Z)V"))
    private void adaptUiFootageFrames(Minecraft client, boolean advanceGameTime) {
        if (Footage.capturing()) {
            Footage.render(() -> client.renderFrame(advanceGameTime));
        } else {
            client.renderFrame(advanceGameTime);
        }
    }

    @Inject(method = "renderFrame(Z)V", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;submit()V"))
    private void adaptUiFootageCopy(boolean advanceGameTime, CallbackInfo callback) {
        Footage.beforeSubmit();
    }
}

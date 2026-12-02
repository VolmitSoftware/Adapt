package art.arcane.adapt.fabric.client.mixin;

import art.arcane.adapt.client.ClientPlatform;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the screen overlays with vanilla's camera overlays, beneath the hotbar and the rest of the HUD. */
@Mixin(Gui.class)
public abstract class GuiScreenEffectsMixin {
    @Inject(method = "renderCameraOverlays", at = @At("TAIL"))
    private void adapt$screenEffects(GuiGraphics graphics, DeltaTracker tracker, CallbackInfo callback) {
        ClientPlatform.renderScreenEffects(graphics);
    }
}

package art.arcane.adapt.fabric.client.mixin;

import art.arcane.adapt.client.ClientPlatform;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the screen overlays after vanilla's vignette and portal overlays, beneath the hotbar and the rest of the HUD. */
@Mixin(Gui.class)
public abstract class GuiScreenEffectsMixin {
    @Inject(method = "render", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;getPlayerMode()Lnet/minecraft/world/level/GameType;",
        ordinal = 0))
    private void adapt$screenEffects(GuiGraphics graphics, float partialTick, CallbackInfo callback) {
        ClientPlatform.renderScreenEffects(graphics);
    }
}

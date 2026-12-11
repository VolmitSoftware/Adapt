package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.enchant.EnchantClueClient;
import art.arcane.adapt.client.ui.MinecraftUiDraw;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.EnchantmentScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lists every hinted enchantment of the hovered offer row; a newly opened table starts with none. The enchanting screen
 * no longer overrides its frame, so the hooks sit on the container screen and act for the enchanting screen only.
 */
@Mixin(AbstractContainerScreen.class)
public abstract class EnchantClueScreenEvents {
    @Unique
    private MinecraftUiDraw adapt$clueDraw;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void adapt$freshClues(CallbackInfo callback) {
        if ((Object) this instanceof EnchantmentScreen) {
            EnchantClueClient.reset();
        }
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"), require = 0)
    private void adapt$clues(GuiGraphicsExtractor graphics, CallbackInfo callback) {
        if (!((Object) this instanceof EnchantmentScreen screen)) {
            return;
        }
        if (adapt$clueDraw == null) {
            adapt$clueDraw = new MinecraftUiDraw();
        }
        EnchantClueClient.render(adapt$clueDraw.bind(graphics), screen.width, screen.height, graphics.mouseX(), graphics.mouseY());
    }
}

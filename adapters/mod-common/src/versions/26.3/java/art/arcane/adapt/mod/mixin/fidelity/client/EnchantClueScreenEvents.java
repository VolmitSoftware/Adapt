package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.enchant.EnchantClueClient;
import art.arcane.adapt.client.ui.MinecraftUiDraw;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.EnchantmentScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lists every hinted enchantment of the hovered offer row; a newly opened table starts with none. */
@Mixin(EnchantmentScreen.class)
public abstract class EnchantClueScreenEvents {
    @Unique
    private final MinecraftUiDraw adapt$draw = new MinecraftUiDraw();

    @Inject(method = "<init>", at = @At("RETURN"))
    private void adapt$freshClues(CallbackInfo callback) {
        EnchantClueClient.reset();
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"), require = 0)
    private void adapt$clues(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick,
                             CallbackInfo callback) {
        Screen screen = (Screen) (Object) this;
        EnchantClueClient.render(adapt$draw.bind(graphics), screen.width, screen.height, mouseX, mouseY);
    }
}

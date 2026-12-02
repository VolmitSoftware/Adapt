package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.screenfx.MenuHeaderClient;
import art.arcane.adapt.client.ui.MinecraftUiDraw;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the header tab of a container the server opened from afar. */
@Mixin(AbstractContainerScreen.class)
public abstract class MenuHeaderEvents {
    @Shadow
    protected int leftPos;
    @Shadow
    protected int topPos;
    @Unique
    private final MinecraftUiDraw adapt$draw = new MinecraftUiDraw();

    @Inject(method = "extractRenderState", at = @At("TAIL"), require = 0)
    private void adapt$header(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick,
                              CallbackInfo callback) {
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) (Object) this;
        MenuHeaderClient.render(adapt$draw.bind(graphics), leftPos, topPos, screen.getMenu());
    }
}

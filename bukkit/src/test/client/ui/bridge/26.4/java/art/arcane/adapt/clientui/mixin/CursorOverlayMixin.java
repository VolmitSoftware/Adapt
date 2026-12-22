package art.arcane.adapt.clientui.mixin;

import art.arcane.adapt.clientui.UiBridge;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws an arrow pointer over every screen; the hidden window has no OS cursor in its framebuffer. The arrow sits at the
 * bridge's own pointer position, shifted by its fraction of a GUI unit, so it moves by window pixels rather than in
 * whole GUI units (3 px steps at scale 3).
 */
@Mixin(Screen.class)
public abstract class CursorOverlayMixin {
    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("RETURN"))
    private void adaptUiPointer(GuiGraphicsExtractor graphics, CallbackInfo callback) {
        int x = graphics.mouseX();
        int y = graphics.mouseY();
        graphics.nextStratum();
        graphics.pose().pushMatrix();
        float shiftX = (float) (UiBridge.cursorX() - x);
        float shiftY = (float) (UiBridge.cursorY() - y);
        // The screen's own mouse position can lag the bridge pointer by a frame; a shift beyond a unit means it moved on.
        graphics.pose().translate(Math.abs(shiftX) < 1.0F ? shiftX : 0.0F, Math.abs(shiftY) < 1.0F ? shiftY : 0.0F);
        for (int row = 0; row < 10; row++) {
            int width = Math.min(row + 1, 7);
            graphics.fill(x, y + row, x + width, y + row + 1, 0xFF111111);
            if (row > 1 && row < 8 && width > 2) {
                graphics.fill(x + 1, y + row, x + width - 1, y + row + 1, 0xFFFFFFFF);
            }
        }
        graphics.fill(x + 3, y + 8, x + 6, y + 12, 0xFF111111);
        graphics.fill(x + 4, y + 8, x + 5, y + 11, 0xFFFFFFFF);
        graphics.pose().popMatrix();
    }
}

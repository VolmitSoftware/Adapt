package art.arcane.adapt.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLMouse;

public final class MinecraftUiInput implements UiInput {
    static UiModifiers modifiers(int bits) {
        return new UiModifiers((bits & InputConstants.MOD_SHIFT) != 0, (bits & InputConstants.MOD_CONTROL) != 0,
                (bits & InputConstants.MOD_ALT) != 0, (bits & InputConstants.MOD_SUPER) != 0);
    }

    @Override
    public double mouseX() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.mouseHandler.getScaledXPos(minecraft.getWindow());
    }

    @Override
    public double mouseY() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.mouseHandler.getScaledYPos(minecraft.getWindow());
    }

    @Override
    public boolean isMouseDown(UiMouseButton button) {
        int held = SDLMouse.SDL_GetMouseState(null, null);
        return switch (button) {
            case LEFT -> (held & SDLMouse.SDL_BUTTON_LMASK) != 0;
            case RIGHT -> (held & SDLMouse.SDL_BUTTON_RMASK) != 0;
            case MIDDLE -> (held & SDLMouse.SDL_BUTTON_MMASK) != 0;
            case OTHER -> false;
        };
    }

    @Override
    public UiModifiers modifiers() {
        Minecraft minecraft = Minecraft.getInstance();
        return new UiModifiers(minecraft.hasShiftDown(), minecraft.hasControlDown(), minecraft.hasAltDown(),
                InputConstants.isKeyDown(InputConstants.KEY_LGUI) || InputConstants.isKeyDown(InputConstants.KEY_RGUI));
    }
}

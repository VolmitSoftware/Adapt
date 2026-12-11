package art.arcane.adapt.client.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLMouse;

/** The physical state of keys and mouse buttons, read past the vanilla key table. */
final class PhysicalKeys {
    private PhysicalKeys() {
    }

    static boolean down(InputConstants.Key key) {
        if (key.getType() == InputConstants.Type.MOUSE) {
            return mouse(key.getValue());
        }
        return key.getValue() >= 0 && InputConstants.isKeyDown(key.getValue());
    }

    /** True while a screen is open or no player is in a world, when bindings do nothing. */
    static boolean away() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.gui.screen() != null || minecraft.player == null;
    }

    static boolean shift() {
        return Minecraft.getInstance().hasShiftDown();
    }

    static boolean control() {
        return Minecraft.getInstance().hasControlDown();
    }

    static boolean alt() {
        return Minecraft.getInstance().hasAltDown();
    }

    private static boolean mouse(int button) {
        int held = SDLMouse.SDL_GetMouseState(null, null);
        return switch (button) {
            case InputConstants.MOUSE_BUTTON_LEFT -> (held & SDLMouse.SDL_BUTTON_LMASK) != 0;
            case InputConstants.MOUSE_BUTTON_RIGHT -> (held & SDLMouse.SDL_BUTTON_RMASK) != 0;
            case InputConstants.MOUSE_BUTTON_MIDDLE -> (held & SDLMouse.SDL_BUTTON_MMASK) != 0;
            default -> false;
        };
    }
}

package art.arcane.adapt.clientui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.sdl.SDLKeyboard;

final class SdlInput {
    private SdlInput() {}

    static void moveMouse(Minecraft client, double x, double y) {
        client.mouseHandler.onMove(client.getWindow().handle(), x, y, x - client.mouseHandler.xpos(), y - client.mouseHandler.ypos());
    }

    static void key(Minecraft client, int key, boolean press, int modifiers) {
        int keycode = SDLKeyboard.SDL_GetKeyFromScancode(key, (short) modifiers, false);
        client.keyboardHandler.keyPress(client.getWindow().handle(), press ? InputConstants.PRESS : InputConstants.RELEASE,
                new KeyEvent(key, keycode, modifiers));
    }
}

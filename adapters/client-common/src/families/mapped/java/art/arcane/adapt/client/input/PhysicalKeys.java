package art.arcane.adapt.client.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** The physical state of keys and mouse buttons, read past the vanilla key table. */
final class PhysicalKeys {
    private PhysicalKeys() {
    }

    static boolean down(InputConstants.Key key) {
        Minecraft minecraft = Minecraft.getInstance();
        if (key.getType() == InputConstants.Type.MOUSE) {
            return mouse(minecraft, key.getValue());
        }
        return key.getValue() >= 0 && InputConstants.isKeyDown(minecraft.getWindow().getWindow(), key.getValue());
    }

    /** True while a screen is open or no player is in a world, when bindings do nothing. */
    static boolean away() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.screen != null || minecraft.player == null;
    }

    static boolean shift() {
        return Screen.hasShiftDown();
    }

    static boolean control() {
        return Screen.hasControlDown();
    }

    static boolean alt() {
        return Screen.hasAltDown();
    }

    private static boolean mouse(Minecraft minecraft, int button) {
        return switch (button) {
            case 0 -> minecraft.mouseHandler.isLeftPressed();
            case 1 -> minecraft.mouseHandler.isRightPressed();
            case 2 -> minecraft.mouseHandler.isMiddlePressed();
            default -> false;
        };
    }
}

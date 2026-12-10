package art.arcane.adapt.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

public final class MinecraftScreens {
    private MinecraftScreens() {
    }

    public static Screen current(Minecraft minecraft) {
        return minecraft.screen;
    }

    public static void show(Screen screen) {
        Minecraft.getInstance().setScreen(screen);
    }
}

package art.arcane.adapt.clientui;

import art.arcane.adapt.clientui.mixin.GameRendererCamera;
import net.minecraft.client.Minecraft;

/** The vertical fov of the last rendered frame, with sprint, effect and fluid modifiers applied. */
final class ViewFov {
    private ViewFov() {
    }

    static double degrees(Minecraft client) {
        return ((GameRendererCamera) client.gameRenderer).adaptUiCamera().getFov();
    }
}

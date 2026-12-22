package art.arcane.adapt.clientui;

import art.arcane.adapt.clientui.mixin.GameRendererFov;
import net.minecraft.client.Minecraft;

/** The vertical fov the renderer uses at the end of the current tick, with sprint, effect and fluid modifiers applied. */
final class ViewFov {
    private ViewFov() {
    }

    static double degrees(Minecraft client) {
        return ((GameRendererFov) client.gameRenderer).adaptUiFov(client.gameRenderer.getMainCamera(), 1.0F, true);
    }
}

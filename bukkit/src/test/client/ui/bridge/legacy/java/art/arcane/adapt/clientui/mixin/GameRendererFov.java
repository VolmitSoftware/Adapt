package art.arcane.adapt.clientui.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(GameRenderer.class)
public interface GameRendererFov {
    @Invoker("getFov")
    double adaptUiFov(Camera camera, float partialTick, boolean useFovSetting);
}

package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.world.WorldSubmit;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The world pass on every loader: world layers submit their meshes as the level renderer finishes collecting the frame,
 * into the collector its entities went to and from the camera it placed them by.
 */
@Mixin(LevelRenderer.class)
public abstract class WorldLayerEvents {
    @Shadow
    @Final
    private SubmitNodeStorage submitNodeStorage;

    @Shadow
    @Final
    private LevelRenderState levelRenderState;

    @Inject(method = "finalizeGizmoCollection", at = @At("HEAD"))
    private void adapt$submitLayers(CallbackInfo callback) {
        WorldSubmit.render(submitNodeStorage, levelRenderState.cameraRenderState);
    }
}

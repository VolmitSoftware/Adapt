package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.world.WorldSubmit;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The world pass on every loader: world layers add their gizmos before the level renderer finalizes the frame's set. */
@Mixin(LevelRenderer.class)
public abstract class WorldLayerEvents {
    @Inject(method = "finalizeGizmoCollection", at = @At("HEAD"))
    private void adapt$submitLayers(CallbackInfo callback) {
        WorldSubmit.render((LevelRenderer) (Object) this);
    }
}

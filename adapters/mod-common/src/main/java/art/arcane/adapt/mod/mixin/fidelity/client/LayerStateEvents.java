package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.layer.LayerCarrier;
import art.arcane.adapt.client.layer.LayerRender;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Gives every living render state a slot for the layers extracted with it. */
@Mixin(LivingEntityRenderState.class)
public abstract class LayerStateEvents implements LayerCarrier {
    @Unique
    private LayerRender.Draw adapt$layerDraw;

    @Override
    public LayerRender.Draw adapt$layers() {
        return adapt$layerDraw;
    }

    @Override
    public void adapt$layers(LayerRender.Draw draw) {
        adapt$layerDraw = draw;
    }
}

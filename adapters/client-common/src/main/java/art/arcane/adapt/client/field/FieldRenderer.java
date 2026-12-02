package art.arcane.adapt.client.field;

import art.arcane.adapt.mod.registry.entity.AdaptEntity;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;

/** Draws nothing: fields show through their look cues, and the other unstyled Adapt entities have no body. */
public final class FieldRenderer<T extends AdaptEntity> extends EntityRenderer<T, EntityRenderState> {
    public FieldRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public EntityRenderState createRenderState() {
        return new EntityRenderState();
    }
}

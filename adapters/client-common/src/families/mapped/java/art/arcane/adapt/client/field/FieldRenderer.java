package art.arcane.adapt.client.field;

import art.arcane.adapt.mod.registry.entity.AdaptEntity;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;

/** Draws nothing: fields show through their look cues, and the other unstyled Adapt entities have no body. */
public final class FieldRenderer<T extends AdaptEntity> extends EntityRenderer<T> {
    public FieldRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(T entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}

package art.arcane.adapt.client.entity;

import art.arcane.adapt.client.field.FieldRenderer;
import art.arcane.adapt.mod.registry.entity.AdaptEntity;
import art.arcane.adapt.mod.registry.entity.AdaptEntityTypes;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.EntityType;

/**
 * Renderers of the eight Adapt entity types. Thrown items, thrown blocks, bolts and hooks draw their shown item or
 * block; fields draw their shell; the other kinds draw nothing until a style renderer for them exists.
 */
public final class EntityStyles {
    private EntityStyles() {
    }

    /** Called once at client construction, on every loader. */
    public static void init() {
    }

    /** The renderer every loader registers for {@code type}. */
    public static <T extends AdaptEntity> EntityRendererProvider<T> renderer(EntityType<T> type) {
        if (type == AdaptEntityTypes.DECOY) {
            return DecoyRenderer::new;
        }
        if (type == AdaptEntityTypes.THROWN_ITEM || type == AdaptEntityTypes.THROWN_BLOCK || type == AdaptEntityTypes.BOLT
                || type == AdaptEntityTypes.HOOK) {
            return StyleRenderer::new;
        }
        return FieldRenderer::new;
    }
}

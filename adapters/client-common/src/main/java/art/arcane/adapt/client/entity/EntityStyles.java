package art.arcane.adapt.client.entity;

import art.arcane.adapt.client.field.FieldRenderer;
import art.arcane.adapt.mod.registry.entity.AdaptEntity;
import art.arcane.adapt.mod.registry.entity.AdaptEntityTypes;
import net.minecraft.client.renderer.entity.EntityRenderer;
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

    /**
     * The renderer every loader registers for {@code type}. Minecraft 26.4 keeps providers in a registry that rejects a
     * value it already holds, and a bare constructor reference is one shared object, so each type gets its own.
     */
    public static <T extends AdaptEntity> EntityRendererProvider<T> renderer(EntityType<T> type) {
        if (type == AdaptEntityTypes.DECOY) {
            return new TypeProvider<>(DecoyRenderer::new);
        }
        if (type == AdaptEntityTypes.THROWN_ITEM || type == AdaptEntityTypes.THROWN_BLOCK || type == AdaptEntityTypes.BOLT
                || type == AdaptEntityTypes.HOOK) {
            return new TypeProvider<>(StyleRenderer::new);
        }
        return new TypeProvider<>(FieldRenderer::new);
    }

    private static final class TypeProvider<T extends AdaptEntity> implements EntityRendererProvider<T> {
        private final EntityRendererProvider<T> renderer;

        private TypeProvider(EntityRendererProvider<T> renderer) {
            this.renderer = renderer;
        }

        @Override
        public EntityRenderer<T, ?> create(Context context) {
            return renderer.create(context);
        }
    }
}

package art.arcane.adapt.fabric.client;

import art.arcane.adapt.client.entity.EntityStyles;
import art.arcane.adapt.mod.registry.entity.AdaptEntity;
import art.arcane.adapt.mod.registry.entity.AdaptEntityTypes;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.world.entity.EntityType;

/** Registers the renderers of the eight Adapt entity types with Fabric. */
public final class FabricEntityRenderers {
    private FabricEntityRenderers() {
    }

    public static void register() {
        for (EntityType<? extends AdaptEntity> type : AdaptEntityTypes.all()) {
            register(type);
        }
    }

    private static <T extends AdaptEntity> void register(EntityType<T> type) {
        EntityRendererRegistry.register(type, EntityStyles.renderer(type));
    }
}

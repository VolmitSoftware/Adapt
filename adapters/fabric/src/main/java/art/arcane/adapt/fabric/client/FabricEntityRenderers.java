package art.arcane.adapt.fabric.client;

import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.client.entity.EntityStyles;
import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.mod.registry.entity.AdaptEntityTypes;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.core.Registry;

/**
 * Registers the renderers of the eight Adapt entity types in the client entity renderer registry, under each entity
 * type's id. Fabric keeps the client registries open until the client entry points have run.
 */
public final class FabricEntityRenderers {
    private FabricEntityRenderers() {
    }

    public static void register() {
        for (EntityKind kind : EntityKind.values()) {
            Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, ModConversions.identifier(kind.id()),
                    EntityStyles.renderer(AdaptEntityTypes.of(kind)));
        }
    }
}

package art.arcane.adapt.forge.client;

import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.client.entity.EntityStyles;
import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.mod.registry.entity.AdaptEntityTypes;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;

/**
 * Registers the renderers of the eight Adapt entity types in the client entity renderer registry, under each entity
 * type's id. Forge 26.4 has no renderer registration event and the client registries are frozen before mods load, so
 * the registry is reopened for these entries and frozen again before the first resource reload builds the renderers.
 */
public final class ForgeEntityRenderers {
    private ForgeEntityRenderers() {
    }

    public static void register() {
        MappedRegistry<EntityRendererProvider<?>> registry = (MappedRegistry<EntityRendererProvider<?>>) BuiltInClientRegistries.ENTITY_RENDERER;
        registry.unfreeze();
        for (EntityKind kind : EntityKind.values()) {
            Registry.register(registry, ModConversions.identifier(kind.id()), EntityStyles.renderer(AdaptEntityTypes.of(kind)));
        }
        registry.freeze();
    }
}

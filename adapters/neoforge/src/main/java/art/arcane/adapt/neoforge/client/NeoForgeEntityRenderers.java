package art.arcane.adapt.neoforge.client;

import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.client.entity.EntityStyles;
import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.mod.registry.entity.AdaptEntityTypes;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.RegisterEvent;

/** Registers the renderers of the eight Adapt entity types in the client entity renderer registry, under each entity type's id. */
public final class NeoForgeEntityRenderers {
    private NeoForgeEntityRenderers() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(NeoForgeEntityRenderers::onRegister);
    }

    private static void onRegister(RegisterEvent event) {
        event.register(ClientRegistries.ENTITY_RENDERER, (RegisterEvent.RegisterHelper<EntityRendererProvider<?>> helper) -> {
            for (EntityKind kind : EntityKind.values()) {
                helper.register(ModConversions.identifier(kind.id()), EntityStyles.renderer(AdaptEntityTypes.of(kind)));
            }
        });
    }
}

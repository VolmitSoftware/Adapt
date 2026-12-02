package art.arcane.adapt.neoforge.client;

import art.arcane.adapt.client.entity.EntityStyles;
import art.arcane.adapt.mod.registry.entity.AdaptEntity;
import art.arcane.adapt.mod.registry.entity.AdaptEntityTypes;
import net.minecraft.world.entity.EntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Registers the renderers of the eight Adapt entity types with NeoForge. */
public final class NeoForgeEntityRenderers {
    private NeoForgeEntityRenderers() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(NeoForgeEntityRenderers::onRegister);
    }

    private static void onRegister(EntityRenderersEvent.RegisterRenderers event) {
        for (EntityType<? extends AdaptEntity> type : AdaptEntityTypes.all()) {
            register(event, type);
        }
    }

    private static <T extends AdaptEntity> void register(EntityRenderersEvent.RegisterRenderers event, EntityType<T> type) {
        event.registerEntityRenderer(type, EntityStyles.renderer(type));
    }
}

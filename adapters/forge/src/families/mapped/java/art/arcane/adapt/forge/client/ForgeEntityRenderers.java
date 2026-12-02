package art.arcane.adapt.forge.client;

import art.arcane.adapt.client.entity.EntityStyles;
import art.arcane.adapt.mod.registry.entity.AdaptEntity;
import art.arcane.adapt.mod.registry.entity.AdaptEntityTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.IEventBus;

/** Registers the renderers of the eight Adapt entity types with Forge. */
public final class ForgeEntityRenderers {
    private ForgeEntityRenderers() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(ForgeEntityRenderers::onRegister);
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

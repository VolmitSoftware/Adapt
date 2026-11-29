package art.arcane.adapt.forge.client;

import art.arcane.adapt.client.AdaptClient;
import art.arcane.adapt.client.ClientPlatform;
import art.arcane.adapt.client.items.look.MinecraftItemLookPack;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.server.packs.PackType;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.client.settings.KeyModifier;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/** Client wiring; AdaptForge calls it only when Forge runs a client. */
public final class AdaptForgeClient {
    private AdaptForgeClient() {
    }

    public static void initialize() {
        AdaptClient client = ClientPlatform.start(new ForgeClientChannel(), FMLPaths.CONFIGDIR.get(),
                (String name, InputConstants.Key key, String category) -> new KeyMapping(name, KeyConflictContext.IN_GAME, KeyModifier.SHIFT, key, category));
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        modBus.addListener((RegisterKeyMappingsEvent event) -> {
            for (KeyMapping mapping : ClientPlatform.keyMappings()) {
                event.register(mapping);
            }
        });
        modBus.addListener((RegisterGuiOverlaysEvent event) -> event.registerAboveAll(ClientPlatform.hudLayer().getPath(),
                (gui, graphics, partialTick, screenWidth, screenHeight) -> ClientPlatform.renderHud(graphics, partialTick)));
        modBus.addListener((AddPackFindersEvent event) -> {
            if (event.getPackType() == PackType.CLIENT_RESOURCES) {
                event.addRepositorySource(MinecraftItemLookPack.SOURCE);
            }
        });
        IEventBus bus = MinecraftForge.EVENT_BUS;
        bus.addListener((TickEvent.ClientTickEvent event) -> {
            if (event.phase == TickEvent.Phase.START) {
                client.tickStart();
            } else {
                client.tick();
            }
        });
        bus.addListener((ClientPlayerNetworkEvent.LoggingIn event) -> client.connected());
        bus.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> client.disconnected());
    }
}

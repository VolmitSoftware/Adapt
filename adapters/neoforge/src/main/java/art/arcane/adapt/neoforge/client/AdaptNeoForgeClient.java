package art.arcane.adapt.neoforge.client;

import art.arcane.adapt.client.AdaptClient;
import art.arcane.adapt.client.ClientPlatform;
import art.arcane.adapt.client.art.MinecraftArtPack;
import art.arcane.adapt.client.items.look.MinecraftItemLookPack;
import art.arcane.adapt.mod.AdaptModIdentity;
import art.arcane.adapt.mod.registry.ModRegistries;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.server.packs.PackType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddPackFindersEvent;

/** Client entry point; NeoForge constructs it only on a client. */
@Mod(value = AdaptModIdentity.ID, dist = Dist.CLIENT)
public final class AdaptNeoForgeClient {
    public AdaptNeoForgeClient(IEventBus modBus) {
        NeoForgeEntityRenderers.register(modBus);
        AdaptClient client = ClientPlatform.start(NeoForgeClientChannel.register(modBus), FMLPaths.CONFIGDIR.get());
        ModRegistries.declare();
        NeoForgeKeyMappings.register(modBus);
        NeoForgeClientFidelity.register(modBus, client);
        modBus.addListener((RegisterGuiLayersEvent event) -> {
            event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, ClientPlatform.screenEffectsLayer(),
                    (GuiGraphicsExtractor graphics) -> ClientPlatform.renderScreenEffects(graphics));
            event.registerAboveAll(ClientPlatform.hudLayer(), (GuiGraphicsExtractor graphics) -> ClientPlatform.renderHud(graphics,
                    Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false)));
        });
        modBus.addListener((AddPackFindersEvent event) -> {
            if (event.getPackType() == PackType.CLIENT_RESOURCES) {
                event.addRepositorySource(MinecraftItemLookPack.SOURCE);
                event.addRepositorySource(MinecraftArtPack.SOURCE);
            }
        });
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Pre event) -> client.tickStart());
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> client.tick());
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingIn event) -> client.connected());
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> client.disconnected());
    }
}

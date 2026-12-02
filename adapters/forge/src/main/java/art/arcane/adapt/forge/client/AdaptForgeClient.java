package art.arcane.adapt.forge.client;

import art.arcane.adapt.client.AdaptClient;
import art.arcane.adapt.client.ClientPlatform;
import art.arcane.adapt.client.art.MinecraftArtPack;
import art.arcane.adapt.client.items.look.MinecraftItemLookPack;
import art.arcane.adapt.mod.registry.ModRegistries;
import net.minecraft.server.packs.PackType;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.client.event.AddGuiOverlayLayersEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.gui.overlay.ForgeLayeredDraw;
import net.minecraftforge.event.TickEvent;

/** Client wiring; AdaptForge calls it only when Forge runs a client. */
public final class AdaptForgeClient {
    private AdaptForgeClient() {
    }

    public static void initialize() {
        AdaptClient client = ClientPlatform.start(new ForgeClientChannel(), FMLPaths.CONFIGDIR.get());
        ModRegistries.declare();
        ForgeKeyMappings.register();
        ForgeClientFidelity.register(client);
        AddGuiOverlayLayersEvent.BUS.addListener((AddGuiOverlayLayersEvent event) -> event.getLayeredDraw()
                .addAbove(ForgeLayeredDraw.PRE_SLEEP_STACK, ClientPlatform.screenEffectsLayer(), ForgeLayeredDraw.CAMERA_OVERLAY,
                        (graphics, tracker) -> ClientPlatform.renderScreenEffects(graphics))
                .add(ClientPlatform.hudLayer(), (graphics, tracker) -> ClientPlatform.renderHud(graphics, tracker.getGameTimeDeltaPartialTick(false))));
        AddPackFindersEvent.BUS.addListener((AddPackFindersEvent event) -> {
            if (event.getPackType() == PackType.CLIENT_RESOURCES) {
                event.addRepositorySource(MinecraftItemLookPack.SOURCE);
                event.addRepositorySource(MinecraftArtPack.SOURCE);
            }
        });
        TickEvent.ClientTickEvent.Pre.BUS.addListener((TickEvent.ClientTickEvent.Pre event) -> client.tickStart());
        TickEvent.ClientTickEvent.Post.BUS.addListener((TickEvent.ClientTickEvent.Post event) -> client.tick());
        ClientPlayerNetworkEvent.LoggingIn.BUS.addListener((ClientPlayerNetworkEvent.LoggingIn event) -> client.connected());
        ClientPlayerNetworkEvent.LoggingOut.BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> client.disconnected());
    }
}

package art.arcane.adapt.fabric.client;

import art.arcane.adapt.client.AdaptClient;
import art.arcane.adapt.client.ClientPlatform;
import art.arcane.optics.gravity.fabric.GravityFabricClient;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class AdaptFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        FabricEntityRenderers.register();
        AdaptClient client = ClientPlatform.start(FabricClientChannel.register(), FabricLoader.getInstance().getConfigDir());
        FabricKeyMappings.register();
        FabricClientFidelity.register(client);
        GravityFabricClient.initialize();
        HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, ClientPlatform.screenEffectsLayer(),
                (GuiGraphicsExtractor graphics) -> ClientPlatform.renderScreenEffects(graphics));
        HudElementRegistry.addLast(ClientPlatform.hudLayer(), (GuiGraphicsExtractor graphics) -> ClientPlatform.renderHud(graphics,
                Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false)));
        ClientTickEvents.START_CLIENT_TICK.register(minecraft -> client.tickStart());
        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> client.tick());
        ClientPlayConnectionEvents.JOIN.register((handler, sender, minecraft) -> client.connected());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> client.disconnected());
    }
}

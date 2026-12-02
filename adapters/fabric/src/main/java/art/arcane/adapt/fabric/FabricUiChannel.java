package art.arcane.adapt.fabric;

import art.arcane.adapt.mod.network.AdaptUiPayload;
import art.arcane.adapt.mod.network.ModClientLink;
import art.arcane.adapt.mod.network.UiChannel;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;

/**
 * Registers {@code adapt:ui} with Fabric networking. A client that does not announce it in the configuration phase is
 * refused with Adapt's message before Fabric's registry sync can refuse it with its own.
 */
final class FabricUiChannel implements UiChannel {
    private FabricUiChannel() {
    }

    static void register() {
        PayloadTypeRegistry.clientboundPlay().register(AdaptUiPayload.TYPE, AdaptUiPayload.CLIENTBOUND_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(AdaptUiPayload.TYPE, AdaptUiPayload.SERVERBOUND_CODEC);
        ServerPlayNetworking.registerGlobalReceiver(AdaptUiPayload.TYPE,
                (AdaptUiPayload payload, ServerPlayNetworking.Context context) -> ModClientLink.receive(context.player(), payload.data()));
        PayloadTypeRegistry.clientboundConfiguration().register(AdaptUiPayload.TYPE, AdaptUiPayload.CLIENTBOUND_CODEC);
        ServerConfigurationConnectionEvents.BEFORE_CONFIGURE.register(FabricUiChannel::requireClient);
        ModClientLink.channel(new FabricUiChannel());
    }

    private static void requireClient(ServerConfigurationPacketListenerImpl handler, MinecraftServer server) {
        if (ServerConfigurationNetworking.canSend(handler, AdaptUiPayload.TYPE)) {
            return;
        }
        Component refusal = ModClientLink.missingClient(handler.getOwner().id());
        if (refusal != null) {
            handler.disconnect(refusal);
        }
    }

    @Override
    public boolean open(ServerPlayer player) {
        return ServerPlayNetworking.canSend(player, AdaptUiPayload.TYPE);
    }

    @Override
    public void send(ServerPlayer player, byte[] frame) {
        ServerPlayNetworking.send(player, new AdaptUiPayload(frame));
    }
}

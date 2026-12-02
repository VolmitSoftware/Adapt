package art.arcane.adapt.fabric;

import art.arcane.adapt.mod.network.AdaptUiPayload;
import art.arcane.adapt.mod.network.ModClientLink;
import art.arcane.adapt.mod.network.UiChannel;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.fabricmc.fabric.api.networking.v1.ServerLoginConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerLoginNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;

import java.util.UUID;

/**
 * Registers {@code adapt:ui} with Fabric networking. Login asks the client about {@code adapt:ui} first, and a client
 * that does not understand it is refused with Adapt's message before Fabric's registry sync can refuse it with its own.
 */
final class FabricUiChannel implements UiChannel {
    private FabricUiChannel() {
    }

    static void register() {
        ServerPlayNetworking.registerGlobalReceiver(AdaptUiPayload.ID, (MinecraftServer server, ServerPlayer player,
                ServerGamePacketListenerImpl handler, FriendlyByteBuf buffer, PacketSender sender) ->
                ModClientLink.receive(player, AdaptUiPayload.readServerbound(buffer).data()));
        ServerLoginConnectionEvents.QUERY_START.register((ServerLoginPacketListenerImpl handler, MinecraftServer server,
                PacketSender sender, ServerLoginNetworking.LoginSynchronizer synchronizer) ->
                sender.sendPacket(AdaptUiPayload.ID, PacketByteBufs.empty()));
        ServerLoginNetworking.registerGlobalReceiver(AdaptUiPayload.ID, (MinecraftServer server, ServerLoginPacketListenerImpl handler,
                boolean understood, FriendlyByteBuf buffer, ServerLoginNetworking.LoginSynchronizer synchronizer,
                PacketSender sender) -> requireClient(handler, understood));
        ModClientLink.channel(new FabricUiChannel());
    }

    private static void requireClient(ServerLoginPacketListenerImpl handler, boolean understood) {
        if (understood) {
            return;
        }
        Component refusal = ModClientLink.missingClient(new UUID(0L, 0L));
        if (refusal != null) {
            handler.disconnect(refusal);
        }
    }

    @Override
    public boolean open(ServerPlayer player) {
        return ServerPlayNetworking.canSend(player, AdaptUiPayload.ID);
    }

    @Override
    public void send(ServerPlayer player, byte[] frame) {
        ServerPlayNetworking.send(player, AdaptUiPayload.ID, new AdaptUiPayload(frame).buffer());
    }
}

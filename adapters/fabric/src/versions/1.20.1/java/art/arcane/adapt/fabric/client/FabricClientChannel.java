package art.arcane.adapt.fabric.client;

import art.arcane.adapt.client.net.ClientTransport;
import art.arcane.adapt.mod.network.AdaptUiPayload;
import art.arcane.adapt.mod.network.UiClientInbound;
import io.netty.util.concurrent.Future;
import io.netty.util.concurrent.GenericFutureListener;
import net.fabricmc.fabric.api.client.networking.v1.ClientLoginNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientHandshakePacketListenerImpl;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.FriendlyByteBuf;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** The client half of {@code adapt:ui} on Fabric; Fabric announces the channel to Fabric and Bukkit servers alike and answers the login query. */
final class FabricClientChannel implements ClientTransport {
    private FabricClientChannel() {
    }

    static FabricClientChannel register() {
        ClientLoginNetworking.registerGlobalReceiver(AdaptUiPayload.ID, (Minecraft minecraft, ClientHandshakePacketListenerImpl handler,
                FriendlyByteBuf buffer, Consumer<GenericFutureListener<? extends Future<? super Void>>> listeners) ->
                CompletableFuture.completedFuture(PacketByteBufs.empty()));
        ClientPlayNetworking.registerGlobalReceiver(AdaptUiPayload.ID, (Minecraft minecraft, ClientPacketListener handler,
                FriendlyByteBuf buffer, PacketSender sender) -> UiClientInbound.accept(AdaptUiPayload.readClientbound(buffer).data()));
        return new FabricClientChannel();
    }

    @Override
    public boolean ready() {
        return Minecraft.getInstance().getConnection() != null && ClientPlayNetworking.canSend(AdaptUiPayload.ID);
    }

    @Override
    public void send(byte[] frame) {
        ClientPlayNetworking.send(AdaptUiPayload.ID, new AdaptUiPayload(frame).buffer());
    }
}

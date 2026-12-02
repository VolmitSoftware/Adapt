package art.arcane.adapt.fabric;

import art.arcane.adapt.mod.fidelity.net.FidelityChannel;
import art.arcane.adapt.mod.fidelity.net.FidelityPayload;
import art.arcane.adapt.mod.fidelity.net.ModFidelityTransport;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

/** Registers adapt:fx and adapt:motion with Fabric and feeds the transport. */
public final class FabricFidelityChannels implements FidelityChannel {
    private FabricFidelityChannels() {
    }

    public static void register() {
        ServerPlayNetworking.registerGlobalReceiver(FidelityPayload.MOTION_ID, (MinecraftServer server, ServerPlayer player,
                ServerGamePacketListenerImpl handler, FriendlyByteBuf buffer, PacketSender sender) ->
                ModFidelityTransport.receive(player, FidelityPayload.read(FidelityPayload.MOTION_ID, buffer, false).data()));
        ModFidelityTransport.channel(new FabricFidelityChannels());
    }

    @Override
    public boolean open(ServerPlayer player, String channel) {
        return ServerPlayNetworking.canSend(player, FidelityPayload.id(channel));
    }

    @Override
    public void send(ServerPlayer player, String channel, byte[] frame) {
        ServerPlayNetworking.send(player, FidelityPayload.id(channel), new FidelityPayload(FidelityPayload.id(channel), frame).buffer());
    }
}

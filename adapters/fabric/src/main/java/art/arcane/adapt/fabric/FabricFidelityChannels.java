package art.arcane.adapt.fabric;

import art.arcane.adapt.mod.fidelity.net.FidelityChannel;
import art.arcane.adapt.mod.fidelity.net.FidelityPayload;
import art.arcane.adapt.mod.fidelity.net.ModFidelityTransport;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

/** Registers adapt:fx and adapt:motion with Fabric and feeds the transport. */
public final class FabricFidelityChannels implements FidelityChannel {
    private FabricFidelityChannels() {
    }

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(FidelityPayload.FX, FidelityPayload.FX_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FidelityPayload.MOTION, FidelityPayload.MOTION_CLIENTBOUND_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(FidelityPayload.MOTION, FidelityPayload.MOTION_SERVERBOUND_CODEC);
        ServerPlayNetworking.registerGlobalReceiver(FidelityPayload.MOTION,
                (FidelityPayload payload, ServerPlayNetworking.Context context) -> ModFidelityTransport.receive(context.player(), payload.data()));
        ModFidelityTransport.channel(new FabricFidelityChannels());
    }

    @Override
    public boolean open(ServerPlayer player, String channel) {
        return ServerPlayNetworking.canSend(player, FidelityPayload.type(channel));
    }

    @Override
    public void send(ServerPlayer player, String channel, byte[] frame) {
        ServerPlayNetworking.send(player, new FidelityPayload(FidelityPayload.type(channel), frame));
    }
}

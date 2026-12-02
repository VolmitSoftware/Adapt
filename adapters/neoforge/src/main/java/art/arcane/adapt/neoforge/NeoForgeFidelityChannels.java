package art.arcane.adapt.neoforge;

import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.mod.fidelity.net.FidelityChannel;
import art.arcane.adapt.mod.fidelity.net.FidelityClientInbound;
import art.arcane.adapt.mod.fidelity.net.FidelityPayload;
import art.arcane.adapt.mod.fidelity.net.ModFidelityTransport;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Registers adapt:fx and adapt:motion as optional NeoForge payloads and feeds the transport. */
public final class NeoForgeFidelityChannels implements FidelityChannel {
    private static final String PROTOCOL = "1";

    private NeoForgeFidelityChannels() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent event) -> {
            PayloadRegistrar registrar = event.registrar(PROTOCOL).optional();
            registrar.playToClient(FidelityPayload.FX, FidelityPayload.FX_CODEC);
            registrar.playBidirectional(FidelityPayload.MOTION, FidelityPayload.MOTION_CLIENTBOUND_CODEC,
                    NeoForgeFidelityChannels::receive);
        });
        ModFidelityTransport.channel(new NeoForgeFidelityChannels());
    }

    @Override
    public boolean open(ServerPlayer player, String channel) {
        return player.connection.hasChannel(FidelityPayload.type(channel));
    }

    @Override
    public void send(ServerPlayer player, String channel, byte[] frame) {
        PacketDistributor.sendToPlayer(player, new FidelityPayload(FidelityPayload.type(channel), frame));
    }

    private static void receive(FidelityPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            ModFidelityTransport.receive(player, payload.data());
            return;
        }
        FidelityClientInbound.accept(FidelityProtocol.MOTION_CHANNEL, payload.data());
    }
}

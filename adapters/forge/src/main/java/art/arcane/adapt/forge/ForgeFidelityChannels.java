package art.arcane.adapt.forge;

import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.mod.fidelity.net.FidelityChannel;
import art.arcane.adapt.mod.fidelity.net.FidelityClientInbound;
import art.arcane.adapt.mod.fidelity.net.FidelityPayload;
import art.arcane.adapt.mod.fidelity.net.ModFidelityTransport;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.network.Channel;
import net.minecraftforge.network.ChannelBuilder;

import java.util.function.BiConsumer;

/** Registers adapt:fx and adapt:motion as optional Forge payload channels and feeds the transport. */
public final class ForgeFidelityChannels implements FidelityChannel {
    private static volatile ForgeFidelityChannels registered;
    private static volatile BiConsumer<Connection, Runnable> orderedHeaders;

    private final Channel<CustomPacketPayload> fx;
    private final Channel<CustomPacketPayload> motion;

    private ForgeFidelityChannels(Channel<CustomPacketPayload> fx, Channel<CustomPacketPayload> motion) {
        this.fx = fx;
        this.motion = motion;
    }

    public static void register() {
        Channel<CustomPacketPayload> fx = ChannelBuilder.named(FidelityPayload.FX_ID).optional().payloadChannel().play()
                .bidirectional().add(FidelityPayload.FX, FidelityPayload.FX_CODEC.cast(), ForgeFidelityChannels::receive)
                .build();
        Channel<CustomPacketPayload> motion = ChannelBuilder.named(FidelityPayload.MOTION_ID).optional().payloadChannel().play()
                .bidirectional().add(FidelityPayload.MOTION, FidelityPayload.MOTION_CLIENTBOUND_CODEC.cast(), ForgeFidelityChannels::receive)
                .build();
        registered = new ForgeFidelityChannels(fx, motion);
        ModFidelityTransport.channel(registered);
    }

    /** Installs the client callback for Forge versions with a separate vanilla packet queue. */
    public static void orderedHeaders(BiConsumer<Connection, Runnable> scheduler) {
        orderedHeaders = scheduler;
    }

    /** Client side: sends one {@code adapt:motion} frame to the server on {@code connection}. */
    public static boolean sendToServer(Connection connection, byte[] frame) {
        ForgeFidelityChannels current = registered;
        if (current == null || connection == null || !current.motion.isRemotePresent(connection)) {
            return false;
        }
        current.motion.send(new FidelityPayload(FidelityPayload.MOTION, frame), connection);
        return true;
    }

    @Override
    public boolean open(ServerPlayer player, String channel) {
        return channel(channel).isRemotePresent(player.connection.getConnection());
    }

    @Override
    public void send(ServerPlayer player, String channel, byte[] frame) {
        channel(channel).send(new FidelityPayload(FidelityPayload.type(channel), frame), player.connection.getConnection());
    }

    private Channel<CustomPacketPayload> channel(String channel) {
        return FidelityProtocol.MOTION_CHANNEL.equals(channel) ? motion : fx;
    }

    private static void receive(FidelityPayload payload, CustomPayloadEvent.Context context) {
        context.setPacketHandled(true);
        if (context.isClientSide()) {
            BiConsumer<Connection, Runnable> scheduler = orderedHeaders;
            if (scheduler == null) {
                FidelityClientInbound.accept(payload.channel(), payload.data());
            } else {
                Connection connection = context.getConnection();
                FidelityClientInbound.accept(payload.channel(), payload.data(), task -> scheduler.accept(connection, task));
            }
            return;
        }
        ServerPlayer sender = context.getSender();
        if (sender != null && payload.type() == FidelityPayload.MOTION) {
            ModFidelityTransport.receive(sender, payload.data());
        }
    }
}

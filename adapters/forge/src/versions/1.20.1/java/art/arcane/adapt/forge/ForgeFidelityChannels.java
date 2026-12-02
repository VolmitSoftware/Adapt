package art.arcane.adapt.forge;

import art.arcane.adapt.mod.fidelity.net.FidelityChannel;
import art.arcane.adapt.mod.fidelity.net.FidelityClientInbound;
import art.arcane.adapt.mod.fidelity.net.FidelityPayload;
import art.arcane.adapt.mod.fidelity.net.ModFidelityTransport;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ServerboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.event.EventNetworkChannel;

/**
 * Registers adapt:fx and adapt:motion as raw event channels that accept a missing peer, so Fabric and Bukkit peers
 * see the same bytes.
 */
public final class ForgeFidelityChannels implements FidelityChannel {
    private static final String PROTOCOL = "1";
    private static volatile ForgeFidelityChannels registered;

    private final EventNetworkChannel fx;
    private final EventNetworkChannel motion;

    private ForgeFidelityChannels(EventNetworkChannel fx, EventNetworkChannel motion) {
        this.fx = fx;
        this.motion = motion;
    }

    public static void register() {
        EventNetworkChannel fx = channel(FidelityPayload.FX_ID);
        EventNetworkChannel motion = channel(FidelityPayload.MOTION_ID);
        registered = new ForgeFidelityChannels(fx, motion);
        ModFidelityTransport.channel(registered);
    }

    /** Client side: sends one {@code adapt:motion} frame to the server on {@code connection}. */
    public static boolean sendToServer(Connection connection, byte[] frame) {
        ForgeFidelityChannels current = registered;
        if (current == null || connection == null || !current.motion.isRemotePresent(connection)) {
            return false;
        }
        connection.send(new ServerboundCustomPayloadPacket(FidelityPayload.MOTION_ID,
                new FidelityPayload(FidelityPayload.MOTION_ID, frame).buffer()));
        return true;
    }

    @Override
    public boolean open(ServerPlayer player, String channel) {
        EventNetworkChannel target = FidelityPayload.MOTION_ID.equals(FidelityPayload.id(channel)) ? motion : fx;
        return target.isRemotePresent(player.connection.connection);
    }

    @Override
    public void send(ServerPlayer player, String channel, byte[] frame) {
        ResourceLocation id = FidelityPayload.id(channel);
        player.connection.send(new ClientboundCustomPayloadPacket(id, new FidelityPayload(id, frame).buffer()));
    }

    private static EventNetworkChannel channel(ResourceLocation id) {
        EventNetworkChannel channel = NetworkRegistry.newEventChannel(id, () -> PROTOCOL,
                NetworkRegistry.acceptMissingOr(PROTOCOL), NetworkRegistry.acceptMissingOr(PROTOCOL));
        channel.addListener((NetworkEvent event) -> receive(id, event));
        return channel;
    }

    private static void receive(ResourceLocation id, NetworkEvent event) {
        if (event.getPayload() == null
                || !(event instanceof NetworkEvent.ServerCustomPayloadEvent || event instanceof NetworkEvent.ClientCustomPayloadEvent)
                || event instanceof NetworkEvent.ServerCustomPayloadLoginEvent || event instanceof NetworkEvent.ClientCustomPayloadLoginEvent) {
            return;
        }
        NetworkEvent.Context context = event.getSource().get();
        context.setPacketHandled(true);
        if (context.getDirection().getReceptionSide().isClient()) {
            FidelityClientInbound.accept(FidelityPayload.channel(id), FidelityPayload.read(id, event.getPayload(), true).data());
            return;
        }
        ServerPlayer sender = context.getSender();
        if (sender != null && FidelityPayload.MOTION_ID.equals(id)) {
            ModFidelityTransport.receive(sender, FidelityPayload.read(id, event.getPayload(), false).data());
        }
    }
}

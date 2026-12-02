package art.arcane.adapt.mod.fidelity.net;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.link.FidelityLinkTransport;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.mod.platform.ModPlatform;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Objects;
import java.util.UUID;

/** The adapt:fx and adapt:motion channels of a mod server: per-player capabilities, byte budget and frame codecs. */
public final class ModFidelityTransport extends FidelityLinkTransport {
    private static volatile FidelityChannel channel = FidelityChannel.NONE;

    public ModFidelityTransport() {
        super(FidelityProtocol.MODDED_TIER, System::currentTimeMillis);
    }

    /** Called once by the loader entry point with its payload registration. */
    public static void channel(FidelityChannel loaderChannel) {
        channel = Objects.requireNonNull(loaderChannel, "loaderChannel");
    }

    /** One serverbound {@code adapt:motion} frame from {@code player}; any thread, handled on the server thread. */
    public static void receive(ServerPlayer player, byte[] frame) {
        MinecraftServer server = ModPlatform.server();
        if (server == null) {
            return;
        }
        if (server.isSameThread()) {
            deliverInbound(player, frame);
            return;
        }
        server.execute(() -> {
            if (!player.hasDisconnected() && server.getPlayerList().getPlayer(player.getUUID()) == player) {
                deliverInbound(player, frame);
            }
        });
    }

    @Override
    protected boolean open(UUID playerId, String channelName) {
        ServerPlayer player = player(playerId);
        return player != null && channel.open(player, channelName);
    }

    @Override
    protected void deliver(UUID playerId, String channelName, byte[] frame) {
        ServerPlayer player = player(playerId);
        if (player != null) {
            channel.send(player, channelName, frame);
        }
    }

    private static void deliverInbound(ServerPlayer player, byte[] frame) {
        FidelityChannels.Transport transport = AdaptPorts.get(FidelityChannels.Transport.class, FidelityChannels.Transport.NONE);
        if (transport instanceof ModFidelityTransport mod) {
            mod.receiveMotion(player.getUUID(), frame);
        }
    }

    private static ServerPlayer player(UUID playerId) {
        MinecraftServer server = ModPlatform.server();
        if (server == null) {
            return null;
        }
        ServerPlayer player = server.getPlayerList().getPlayer(playerId);
        return player == null || player.hasDisconnected() ? null : player;
    }
}

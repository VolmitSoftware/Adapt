package art.arcane.adapt.mod.network;

import art.arcane.adapt.mod.platform.ModPlatform;
import art.arcane.adapt.mod.platform.ModText;
import art.arcane.adapt.pack.link.PackLink;
import art.arcane.adapt.pack.link.PackOffer;
import art.arcane.adapt.pack.link.PackState;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundResourcePackPopPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * {@link PackLink} over the vanilla resource pack push and pop packets. Client reports arrive from
 * {@code ResourcePackResponseMixin} on the server thread. A report made while the client configures, such as for the
 * pack server.properties sets, comes before the player joins; the last one is passed on at join, as Bukkit reports a
 * pack loaded before join. Register {@link #LINK} with the core registrar for the join and quit events.
 */
public final class ModPackLink implements PackLink {
    public static final ModPackLink LINK = new ModPackLink(new ServerPlayers());

    private final Players players;
    private final Map<UUID, Report> configuring = new ConcurrentHashMap<>();
    private volatile StatusListener listener;

    ModPackLink(Players players) {
        this.players = Objects.requireNonNull(players, "players");
    }

    /** Where offers and disconnects go: online players by id. */
    interface Players {
        void send(UUID playerId, Packet<?> packet);

        void disconnect(UUID playerId, Component reason);

        /** The remote address of the player's connection, or null when they are not online. */
        SocketAddress address(UUID playerId);
    }

    /** One client report from a player in the game; server thread. */
    public void played(UUID playerId, ServerboundResourcePackPacket packet) {
        StatusListener active = listener;
        if (active != null) {
            active.status(playerId, packet.id(), state(packet.action()));
        }
    }

    /** One client report from a player still configuring; server thread. */
    public void configured(UUID playerId, ServerboundResourcePackPacket packet) {
        configuring.put(playerId, new Report(packet.id(), state(packet.action())));
    }

    @Handle(priority = EventPriority.LOW)
    public void on(PlayerJoinEvent event) {
        UUID playerId = event.player().uuid();
        Report report = configuring.remove(playerId);
        StatusListener active = listener;
        if (report != null && active != null) {
            active.status(playerId, report.packId(), report.state());
        }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerQuitEvent event) {
        configuring.remove(event.player().uuid());
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public void offer(UUID playerId, PackOffer offer) {
        Optional<Component> prompt = offer.prompt().isEmpty() ? Optional.empty() : Optional.of(ModText.component(offer.prompt()));
        players.send(playerId, new ClientboundResourcePackPushPacket(offer.packId(), offer.url(), offer.sha1Hex(), offer.required(), prompt));
    }

    @Override
    public void remove(UUID playerId, UUID packId) {
        players.send(playerId, new ClientboundResourcePackPopPacket(Optional.of(packId)));
    }

    @Override
    public void disconnect(UUID playerId, String message) {
        players.disconnect(playerId, ModText.component(message));
    }

    @Override
    public InetAddress address(UUID playerId) {
        return players.address(playerId) instanceof InetSocketAddress socket ? socket.getAddress() : null;
    }

    @Override
    public void listen(StatusListener next) {
        listener = next;
    }

    static PackState state(ServerboundResourcePackPacket.Action action) {
        return switch (action) {
            case ACCEPTED -> PackState.ACCEPTED;
            case DOWNLOADED -> PackState.DOWNLOADED;
            case SUCCESSFULLY_LOADED -> PackState.LOADED;
            case DECLINED -> PackState.DECLINED;
            case FAILED_DOWNLOAD, INVALID_URL -> PackState.DOWNLOAD_FAILED;
            case FAILED_RELOAD -> PackState.FAILED;
            case DISCARDED -> PackState.DISCARDED;
        };
    }

    private record Report(UUID packId, PackState state) {
    }

    /** The running server's players; sends hop to the server thread. */
    private static final class ServerPlayers implements Players {
        @Override
        public void send(UUID playerId, Packet<?> packet) {
            withPlayer(playerId, (ServerPlayer player) -> player.connection.send(packet));
        }

        @Override
        public void disconnect(UUID playerId, Component reason) {
            withPlayer(playerId, (ServerPlayer player) -> player.connection.disconnect(reason));
        }

        @Override
        public SocketAddress address(UUID playerId) {
            MinecraftServer server = ModPlatform.server();
            ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(playerId);
            return player == null || player.connection == null ? null : player.connection.getRemoteAddress();
        }

        private static void withPlayer(UUID playerId, Consumer<ServerPlayer> action) {
            MinecraftServer server = ModPlatform.server();
            if (server == null) {
                return;
            }
            server.execute(() -> {
                ServerPlayer player = server.getPlayerList().getPlayer(playerId);
                if (player != null && !player.hasDisconnected()) {
                    action.accept(player);
                }
            });
        }
    }
}

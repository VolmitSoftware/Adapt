package art.arcane.adapt.mod.network;

import art.arcane.adapt.pack.link.PackOffer;
import art.arcane.adapt.pack.link.PackState;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundResourcePackPopPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.net.UnknownHostException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModPackLinkTest {
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID PACK = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    private static final String SHA1 = "0123456789abcdef0123456789abcdef01234567";

    private final List<String> heard = new ArrayList<>();
    private final FakePlayers players = new FakePlayers();
    private final ModPackLink link = new ModPackLink(players);

    private void listen() {
        link.listen((UUID playerId, UUID packId, PackState state) -> heard.add(playerId + " " + packId + " " + state));
    }

    @Test
    void offerPushesThePackWithItsHashPromptAndRequiredFlag() {
        link.offer(PLAYER, new PackOffer(PACK, "https://example.invalid/pack.zip", SHA1, "Book menus", true));

        assertEquals(1, players.sent.size());
        ClientboundResourcePackPushPacket push = (ClientboundResourcePackPushPacket) players.sent.getFirst().packet();
        assertEquals(PLAYER, players.sent.getFirst().playerId());
        assertEquals(PACK, push.id());
        assertEquals("https://example.invalid/pack.zip", push.url());
        assertEquals(SHA1, push.hash());
        assertTrue(push.required());
        assertEquals("Book menus", push.prompt().orElseThrow().getString());
    }

    @Test
    void addressIsTheConnectionsRemoteHost() throws UnknownHostException {
        InetAddress remote = InetAddress.getByName("203.0.113.9");
        players.address = new InetSocketAddress(remote, 51234);

        assertEquals(remote, link.address(PLAYER));
    }

    @Test
    void addressIsUnknownWithoutAnInternetConnection() {
        assertNull(link.address(PLAYER));
        players.address = new SocketAddress() {
        };
        assertNull(link.address(PLAYER));
    }

    @Test
    void optionalOfferWithoutPromptSendsNoPrompt() {
        link.offer(PLAYER, new PackOffer(PACK, "https://example.invalid/pack.zip", SHA1, "", false));

        ClientboundResourcePackPushPacket push = (ClientboundResourcePackPushPacket) players.sent.getFirst().packet();
        assertFalse(push.required());
        assertEquals(Optional.empty(), push.prompt());
    }

    @Test
    void removePopsOnlyThatPack() {
        link.remove(PLAYER, PACK);

        ClientboundResourcePackPopPacket pop = (ClientboundResourcePackPopPacket) players.sent.getFirst().packet();
        assertEquals(Optional.of(PACK), pop.id());
    }

    @Test
    void disconnectCarriesTheMessage() {
        link.disconnect(PLAYER, "Load the pack");

        assertEquals(PLAYER, players.kicked.getFirst().playerId());
        assertEquals("Load the pack", players.kicked.getFirst().reason().getString());
    }

    @Test
    void everyClientActionMapsToAPackState() {
        Map<ServerboundResourcePackPacket.Action, PackState> expected = new EnumMap<>(ServerboundResourcePackPacket.Action.class);
        expected.put(ServerboundResourcePackPacket.Action.ACCEPTED, PackState.ACCEPTED);
        expected.put(ServerboundResourcePackPacket.Action.DOWNLOADED, PackState.DOWNLOADED);
        expected.put(ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED, PackState.LOADED);
        expected.put(ServerboundResourcePackPacket.Action.DECLINED, PackState.DECLINED);
        expected.put(ServerboundResourcePackPacket.Action.FAILED_DOWNLOAD, PackState.DOWNLOAD_FAILED);
        expected.put(ServerboundResourcePackPacket.Action.INVALID_URL, PackState.DOWNLOAD_FAILED);
        expected.put(ServerboundResourcePackPacket.Action.FAILED_RELOAD, PackState.FAILED);
        expected.put(ServerboundResourcePackPacket.Action.DISCARDED, PackState.DISCARDED);

        for (ServerboundResourcePackPacket.Action action : ServerboundResourcePackPacket.Action.values()) {
            assertEquals(expected.get(action), ModPackLink.state(action), action.name());
        }
    }

    @Test
    void reportInTheGameIsPassedOnAtOnce() {
        listen();

        link.played(PLAYER, new ServerboundResourcePackPacket(PACK, ServerboundResourcePackPacket.Action.DECLINED));

        assertEquals(List.of(PLAYER + " " + PACK + " " + PackState.DECLINED), heard);
    }

    @Test
    void lastReportWhileConfiguringIsPassedOnOnceAtJoin() {
        listen();
        link.configured(PLAYER, new ServerboundResourcePackPacket(PACK, ServerboundResourcePackPacket.Action.ACCEPTED));
        link.configured(PLAYER, new ServerboundResourcePackPacket(PACK, ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED));
        assertEquals(List.of(), heard);

        link.on(new PlayerJoinEvent(player(PLAYER)));
        link.on(new PlayerJoinEvent(player(PLAYER)));

        assertEquals(List.of(PLAYER + " " + PACK + " " + PackState.LOADED), heard);
    }

    @Test
    void quitDropsAReportWhileConfiguring() {
        listen();
        link.configured(PLAYER, new ServerboundResourcePackPacket(PACK, ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED));

        link.on(new PlayerQuitEvent(player(PLAYER)));
        link.on(new PlayerJoinEvent(player(PLAYER)));

        assertEquals(List.of(), heard);
    }

    @Test
    void joinWithoutReportSaysNothing() {
        listen();

        link.on(new PlayerJoinEvent(player(PLAYER)));

        assertEquals(List.of(), heard);
    }

    private static PlayerRef player(UUID id) {
        return (PlayerRef) Proxy.newProxyInstance(PlayerRef.class.getClassLoader(), new Class<?>[] {PlayerRef.class},
                (Object proxy, Method method, Object[] arguments) -> switch (method.getName()) {
                    case "uuid" -> id;
                    case "equals" -> proxy == arguments[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "player " + id;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private record Sent(UUID playerId, Packet<?> packet) {
    }

    private record Kick(UUID playerId, Component reason) {
    }

    private static final class FakePlayers implements ModPackLink.Players {
        private final List<Sent> sent = new ArrayList<>();
        private final List<Kick> kicked = new ArrayList<>();
        private SocketAddress address;

        @Override
        public void send(UUID playerId, Packet<?> packet) {
            sent.add(new Sent(playerId, packet));
        }

        @Override
        public void disconnect(UUID playerId, Component reason) {
            kicked.add(new Kick(playerId, reason));
        }

        @Override
        public SocketAddress address(UUID playerId) {
            return address;
        }
    }
}

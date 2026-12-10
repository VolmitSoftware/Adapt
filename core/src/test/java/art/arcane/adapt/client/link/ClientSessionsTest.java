package art.arcane.adapt.client.link;

import art.arcane.adapt.testkit.TestBuilds;
import java.util.Map;
import art.arcane.adapt.client.protocol.BuildStamp;
import art.arcane.adapt.client.protocol.ServerTier;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.ClientCapability;
import art.arcane.adapt.client.protocol.ClientFrame;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.ClientProtocolException;
import art.arcane.adapt.client.protocol.FeedbackKind;
import art.arcane.adapt.client.protocol.FrameCodec;
import art.arcane.adapt.client.protocol.FrameFragments;
import art.arcane.adapt.client.protocol.FrameLimits;
import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.protocol.ServerFrame;
import art.arcane.adapt.client.protocol.ServerInfo;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ClientSessionsTest {
  private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-00000000000a");
  private static final BuildStamp MODDED_BUILD = new BuildStamp("3.0.0", "abc", "neoforge", "26.3", Map.of("adapt", "1", "example", "2"));
  private static final ServerInfo SERVER = new ServerInfo(ServerTier.BUKKIT, new BuildStamp("3.0.0", "test", "neoforge", "26.3", Map.of()), ClientProtocol.SCREENS | ClientProtocol.PANEL | ClientProtocol.HUD);

  private final RecordingLink link = new RecordingLink();
  private final RecordingHandler handler = new RecordingHandler();
  private long now = 1_000L;
  private final ClientSessions sessions = new ClientSessions(SERVER, handler, () -> link, () -> now);

  @Test
  void helloNegotiatesAndAcceptsWithTheSharedMask() throws ClientProtocolException {
    sessions.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL, TestBuilds.CLIENT)));

    int shared = ClientProtocol.SCREENS | ClientProtocol.PANEL | ClientProtocol.HUD;
    assertThat(handler.negotiated).containsExactly(new ClientCapability(ClientProtocol.VERSION, shared));
    assertThat(link.decoded()).containsExactly(new ServerFrame.Accept(ClientProtocol.VERSION, new ServerInfo(ServerTier.BUKKIT, new BuildStamp("3.0.0", "test", "neoforge", "26.3", Map.of()), shared)));
    assertThat(sessions.has(PLAYER, ClientProtocol.HUD)).isTrue();
    assertThat(sessions.has(PLAYER, ClientProtocol.TOASTS)).isFalse();
  }

  @Test
  void framesBeforeHelloAreIgnoredAndFramesAfterArePassedOn() throws ClientProtocolException {
    ClientFrame open = new ClientFrame.Open(new Route.Skills());

    sessions.receive(PLAYER, FrameCodec.encodeClient(open));
    assertThat(handler.frames).isEmpty();

    sessions.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL, TestBuilds.CLIENT)));
    sessions.receive(PLAYER, FrameCodec.encodeClient(open));
    assertThat(handler.frames).containsExactly(open);
  }

  @Test
  void helloZeroWithdrawsAndStopsDispatch() throws ClientProtocolException {
    sessions.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL, TestBuilds.CLIENT)));
    sessions.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.Hello(0, 0, TestBuilds.CLIENT)));
    sessions.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.PanelClosed(1)));

    assertThat(handler.withdrawn).containsExactly(PLAYER);
    assertThat(sessions.capability(PLAYER)).isEmpty();
    assertThat(handler.frames).isEmpty();
    assertThat(sessions.send(PLAYER, new ServerFrame.HudClear("x"))).isFalse();
  }

  @Test
  void withdrawingWithoutNegotiatingReportsNothing() throws ClientProtocolException {
    sessions.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.Hello(0, 0, TestBuilds.CLIENT)));
    sessions.quit(PLAYER);

    assertThat(handler.withdrawn).isEmpty();
  }

  @Test
  void quitForgetsTheCapability() throws ClientProtocolException {
    sessions.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL, TestBuilds.CLIENT)));
    sessions.quit(PLAYER);

    assertThat(sessions.has(PLAYER, ClientProtocol.SCREENS)).isFalse();
    assertThat(handler.withdrawn).containsExactly(PLAYER);
  }

  @Test
  void repeatedMalformedFramesResetThePlayerToTheFallback() throws ClientProtocolException {
    sessions.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL, TestBuilds.CLIENT)));

    sessions.receive(PLAYER, new byte[] {(byte) 99});
    sessions.receive(PLAYER, new byte[] {(byte) 99});
    assertThat(sessions.capability(PLAYER)).isPresent();

    sessions.receive(PLAYER, new byte[] {(byte) 99});
    assertThat(sessions.capability(PLAYER)).isEmpty();
    assertThat(handler.withdrawn).containsExactly(PLAYER);
  }

  @Test
  void aRepeatedHelloFromANegotiatedPlayerChangesNothing() throws ClientProtocolException {
    byte[] hello = FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL, TestBuilds.CLIENT));
    for (int index = 0; index < 10; index++) {
      sessions.receive(PLAYER, hello);
    }

    assertThat(handler.negotiated).hasSize(1);
    assertThat(link.decoded()).hasSize(1);
    assertThat(handler.withdrawn).isEmpty();
  }

  @Test
  void renegotiatingBeyondTheBudgetDropsThePlayerUntilTheWindowPasses() throws ClientProtocolException {
    byte[] hello = FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL, TestBuilds.CLIENT));
    byte[] withdraw = FrameCodec.encodeClient(new ClientFrame.Hello(0, 0, TestBuilds.CLIENT));
    for (int index = 0; index < 10; index++) {
      sessions.receive(PLAYER, hello);
      sessions.receive(PLAYER, withdraw);
    }
    sessions.receive(PLAYER, hello);

    assertThat(handler.negotiated).hasSize(FrameLimits.MAX_NEGOTIATIONS);
    assertThat(sessions.capability(PLAYER)).isEmpty();

    now += FrameLimits.NEGOTIATION_WINDOW_MILLIS;
    sessions.receive(PLAYER, hello);
    assertThat(handler.negotiated).hasSize(FrameLimits.MAX_NEGOTIATIONS + 1);
    assertThat(sessions.capability(PLAYER)).isPresent();
  }

  @Test
  void aModdedServerDisconnectsAClientThatKeepsRenegotiating() throws ClientProtocolException {
    ClientSessions modded = modded();
    byte[] hello = FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL, MODDED_BUILD));
    byte[] fewer = FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL & ~ClientProtocol.TOASTS, MODDED_BUILD));
    for (int index = 0; index < 10; index++) {
      modded.receive(PLAYER, hello);
      modded.receive(PLAYER, fewer);
    }

    assertThat(handler.negotiated).hasSize(FrameLimits.MAX_NEGOTIATIONS);
    assertThat(link.refusals).extracting(ClientRefusal::kind).contains(ClientRefusal.Kind.LOST);
  }

  @Test
  void floodsBeyondTheRateAreDropped() throws ClientProtocolException {
    sessions.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL, TestBuilds.CLIENT)));
    byte[] closed = FrameCodec.encodeClient(new ClientFrame.PanelClosed(1));
    for (int index = 0; index < 100; index++) {
      sessions.receive(PLAYER, closed);
    }

    assertThat(handler.frames).hasSizeLessThan(60);
  }

  @Test
  void sendEncodesOnlyForNegotiatedPlayersWithAnOpenChannel() throws ClientProtocolException {
    ServerFrame toast = new ServerFrame.HudClear("adapt:xp");
    assertThat(sessions.send(PLAYER, toast)).isFalse();

    sessions.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL, TestBuilds.CLIENT)));
    assertThat(sessions.send(PLAYER, toast)).isTrue();

    link.open.remove(PLAYER);
    assertThat(sessions.send(PLAYER, toast)).isFalse();
    assertThat(link.decoded()).endsWith(toast);
  }

  @Test
  void aFrameOverTheLinkLimitIsSentAsBackToBackFragmentsThatReassemble() throws ClientProtocolException {
    sessions.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL, TestBuilds.CLIENT)));
    link.maxPayload = 64;
    ServerFrame feedback = new ServerFrame.Feedback(FeedbackKind.INFO, "x".repeat(300));
    int before = link.sent.size();

    assertThat(sessions.send(PLAYER, feedback)).isTrue();

    List<byte[]> payloads = link.sent.subList(before, link.sent.size());
    assertThat(payloads).hasSizeGreaterThan(1).allSatisfy((byte[] payload) -> {
      assertThat(payload.length).isLessThanOrEqualTo(64);
      assertThat(payload[0]).isEqualTo((byte) FrameFragments.OPCODE);
    });
    FrameFragments.Assembler assembler = new FrameFragments.Assembler(FrameLimits.MAX_S2C_BYTES);
    byte[] whole = null;
    for (byte[] payload : payloads) {
      whole = assembler.accept(payload);
    }
    assertThat(FrameCodec.decodeServer(whole, ClientProtocol.VERSION)).isEqualTo(feedback);
  }

  @Test
  void aFrameThatFitsIsSentUnchanged() throws ClientProtocolException {
    sessions.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL, TestBuilds.CLIENT)));
    ServerFrame clear = new ServerFrame.HudClear("adapt:xp");

    sessions.send(PLAYER, clear);

    assertThat(link.sent.get(link.sent.size() - 1)).isEqualTo(FrameCodec.encodeServer(clear, ClientProtocol.VERSION));
  }

  @Test
  void fragmentedClientFramesAreJoinedBeforeDispatch() throws ClientProtocolException {
    sessions.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL, TestBuilds.CLIENT)));
    ClientFrame input = new ClientFrame.PanelInput(3, 4, 5, "y".repeat(500));

    for (byte[] payload : FrameFragments.split(FrameCodec.encodeClient(input), 100)) {
      sessions.receive(PLAYER, payload);
    }

    assertThat(handler.frames).containsExactly(input);
  }

  @Test
  void aFrameBetweenFragmentsIsAViolationAndTheNextFrameStillWorks() throws ClientProtocolException {
    sessions.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL, TestBuilds.CLIENT)));
    List<byte[]> pieces = FrameFragments.split(FrameCodec.encodeClient(new ClientFrame.PanelInput(3, 4, 5, "z".repeat(500))), 100);
    ClientFrame closed = new ClientFrame.PanelClosed(9);

    sessions.receive(PLAYER, pieces.get(0));
    sessions.receive(PLAYER, FrameCodec.encodeClient(closed));
    sessions.receive(PLAYER, FrameCodec.encodeClient(closed));

    assertThat(handler.frames).containsExactly(closed);
    assertThat(sessions.capability(PLAYER)).isPresent();
  }

  @Test
  void aModdedServerAcceptsItsOwnBuild() throws ClientProtocolException {
    ClientSessions modded = modded();

    modded.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL, MODDED_BUILD)));
    modded.requireClient(PLAYER);

    assertThat(modded.capability(PLAYER)).isPresent();
    assertThat(link.refusals).isEmpty();
  }

  @Test
  void aModdedServerRefusesAnotherBuild() throws ClientProtocolException {
    ClientSessions modded = modded();
    BuildStamp older = new BuildStamp("3.0.0", "older", "neoforge", "26.3", Map.of());

    modded.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL, older)));

    assertThat(modded.capability(PLAYER)).isEmpty();
    assertThat(link.refusals).containsExactly(ClientRefusal.mismatch(MODDED_BUILD, older));
    assertThat(link.decoded()).isEmpty();
  }

  @Test
  void aModdedServerRefusesAClientWithoutEveryFidelityCapability() throws ClientProtocolException {
    ClientSessions modded = modded();

    modded.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION,
        ClientProtocol.ALL & ~FidelityProtocol.GRAVITY, MODDED_BUILD)));

    assertThat(modded.capability(PLAYER)).isEmpty();
    assertThat(link.refusals).extracting(ClientRefusal::kind).containsExactly(ClientRefusal.Kind.MISMATCH);
  }

  @Test
  void aModdedServerRefusesAnotherWireVersion() throws ClientProtocolException {
    ClientSessions modded = modded();

    modded.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION + 1, ClientProtocol.ALL, MODDED_BUILD)));

    assertThat(link.refusals).extracting(ClientRefusal::kind).containsExactly(ClientRefusal.Kind.MISMATCH);
  }

  @Test
  void aModdedServerNamesTheNamespacesWhoseDeclarationsDiffer() throws ClientProtocolException {
    ClientSessions modded = modded();
    BuildStamp other = new BuildStamp("3.0.0", "abc", "neoforge", "26.3", Map.of("adapt", "1", "extra", "9"));

    modded.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL, other)));

    assertThat(link.refusals).extracting(ClientRefusal::namespaces).containsExactly(List.of("example", "extra"));
  }

  @Test
  void aModdedServerDisconnectsInsteadOfFallingBack() throws ClientProtocolException {
    ClientSessions modded = modded();
    modded.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL, MODDED_BUILD)));

    modded.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.Hello(0, 0, MODDED_BUILD)));

    assertThat(handler.withdrawn).containsExactly(PLAYER);
    assertThat(link.refusals).extracting(ClientRefusal::kind).containsExactly(ClientRefusal.Kind.MISSING);
  }

  @Test
  void aModdedServerDisconnectsAfterRepeatedMalformedFrames() throws ClientProtocolException {
    ClientSessions modded = modded();
    modded.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL, MODDED_BUILD)));

    for (int index = 0; index < 3; index++) {
      modded.receive(PLAYER, new byte[] {(byte) 99});
    }

    assertThat(link.refusals).extracting(ClientRefusal::kind).containsExactly(ClientRefusal.Kind.LOST);
  }

  @Test
  void aModdedServerDisconnectsAPlayerWhoseClientNeverSaidHello() {
    ClientSessions modded = modded();

    modded.requireClient(PLAYER);

    assertThat(link.refusals).containsExactly(ClientRefusal.missing(MODDED_BUILD));
  }

  @Test
  void aBukkitServerKeepsPlayersWithoutTheClient() throws ClientProtocolException {
    BuildStamp older = new BuildStamp("2.9.0", "older", "fabric", "26.1", Map.of());
    sessions.receive(PLAYER, FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL, older)));
    sessions.requireClient(UUID.randomUUID());

    assertThat(sessions.capability(PLAYER)).isPresent();
    assertThat(link.refusals).isEmpty();
  }

  private ClientSessions modded() {
    return new ClientSessions(new ServerInfo(ServerTier.MODDED, MODDED_BUILD, ClientProtocol.ALL), handler, () -> link, () -> now);
  }

  @Test
  void theNoneLinkIsClosed() {
    assertThat(ClientLink.NONE.open(PLAYER)).isFalse();
    assertThat(ClientLink.current()).isSameAs(ClientLink.NONE);
  }

  private static final class RecordingLink implements ClientLink {
    private final Set<UUID> open = new HashSet<>(Set.of(PLAYER));
    private final List<byte[]> sent = new ArrayList<>();
    private final List<ClientRefusal> refusals = new ArrayList<>();
    private int maxPayload = FrameLimits.MAX_S2C_BYTES;

    @Override
    public int maxPayloadBytes() {
      return maxPayload;
    }

    @Override
    public boolean open(UUID playerId) {
      return open.contains(playerId);
    }

    @Override
    public void send(UUID playerId, byte[] frame) {
      sent.add(frame);
    }

    @Override
    public void disconnect(UUID playerId, ClientRefusal refusal) {
      refusals.add(refusal);
    }

    List<ServerFrame> decoded() throws ClientProtocolException {
      List<ServerFrame> frames = new ArrayList<>();
      for (byte[] frame : sent) {
        frames.add(FrameCodec.decodeServer(frame, ClientProtocol.VERSION));
      }
      return frames;
    }
  }

  private static final class RecordingHandler implements ClientFrameHandler {
    private final List<ClientCapability> negotiated = new ArrayList<>();
    private final List<UUID> withdrawn = new ArrayList<>();
    private final List<ClientFrame> frames = new ArrayList<>();

    @Override
    public void negotiated(UUID playerId, ClientCapability capability) {
      negotiated.add(capability);
    }

    @Override
    public void withdrawn(UUID playerId) {
      withdrawn.add(playerId);
    }

    @Override
    public void handle(UUID playerId, ClientFrame frame) {
      frames.add(frame);
    }
  }
}

package art.arcane.adapt.engine.fx;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.ServerTier;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.engine.bridge.FxBridge;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.util.config.TomlCodec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Who plays a cue that follows an entity on a plugin server, where only some clients may know cues. */
class FxAttachViewersTest {
  private static final Id CUE = Id.adapt("test_cue");

  private final Set<UUID> cueClients = new HashSet<>();
  private final List<UUID> sent = new ArrayList<>();
  private ContentComponent owner;
  private EntityRef entity;
  private PlayerRef modded;
  private PlayerRef vanilla;
  private WorldRef world;

  @BeforeEach
  void install() {
    TestCores.setField(TestCores.install(), "adaptServer", server());
    AdaptPorts.install(FidelityChannels.Transport.class, new FidelityChannels.Transport() {
      @Override
      public boolean has(UUID player, int capabilityBit) {
        return capabilityBit == FidelityProtocol.FX_CUES && cueClients.contains(player);
      }

      @Override
      public void send(UUID player, FxFrame frame, FxPriority priority) {
        if (frame instanceof FxFrame.CueAttach) {
          sent.add(player);
        }
      }
    });
    owner = mock(ContentComponent.class);
    when(owner.areParticlesEnabled()).thenReturn(true);
    when(owner.areSoundsEnabled()).thenReturn(true);
    world = mock(WorldRef.class);
    entity = mock(EntityRef.class);
    when(entity.uuid()).thenReturn(UUID.randomUUID());
    when(entity.isValid()).thenReturn(true);
    when(entity.world()).thenReturn(world);
    modded = player();
    vanilla = player();
    cueClients.add(modded.uuid());
  }

  @AfterEach
  void clear() {
    AdaptPorts.uninstall(ServerTier.class);
    AdaptPorts.uninstall(FidelityChannels.Transport.class);
    TestCores.clear();
  }

  @Test
  void itPlaysOnAPluginServerWhenEveryClientInTheWorldKnowsCues() throws Exception {
    PlayerRef other = player();
    cueClients.add(other.uuid());
    when(world.players()).thenReturn(List.of(modded, other));

    FxAttach attach = drawn(() -> new FxBridge().attach(owner, entity, FxCue.of(CUE), FxKind.AESTHETIC, null));

    assertThat(attach.active()).isTrue();
    assertThat(sent).containsExactly(modded.uuid(), other.uuid());
  }

  @Test
  void theCallerKeepsItsTimelineWhileSomeoneCannotPlayTheCue() throws Exception {
    when(world.players()).thenReturn(List.of(modded, vanilla));

    FxAttach attach = drawn(() -> new FxBridge().attach(owner, entity, FxCue.of(CUE), FxKind.AESTHETIC, null));

    assertThat(attach.active()).isFalse();
    assertThat(sent).isEmpty();
  }

  @Test
  void aSightOfTheirOwnPlaysForACueClientWhoeverElseIsAround() throws Exception {
    when(world.players()).thenReturn(List.of(modded, vanilla));
    when(modded.world()).thenReturn(world);
    when(modded.isValid()).thenReturn(true);

    FxAttach attach = drawn(() -> new FxBridge().attachOwn(owner, modded, FxCue.of(CUE), FxKind.AESTHETIC));

    assertThat(attach.active()).isTrue();
    assertThat(sent).containsExactly(modded.uuid());
  }

  @Test
  void aSightOfTheirOwnFallsBackForAVanillaClient() throws Exception {
    when(vanilla.world()).thenReturn(world);
    when(vanilla.isValid()).thenReturn(true);

    FxAttach attach = drawn(() -> new FxBridge().attachOwn(owner, vanilla, FxCue.of(CUE), FxKind.AESTHETIC));

    assertThat(attach.active()).isFalse();
    assertThat(sent).isEmpty();
  }

  @Test
  void anOptionalAttachmentReachesTheCueClientsOfAMixedServer() throws Exception {
    when(world.players()).thenReturn(List.of(modded, vanilla));

    FxAttach attach = drawn(() -> new FxBridge().attachForClients(owner, entity, FxCue.of(CUE), FxKind.AESTHETIC, null));

    assertThat(attach.active()).isTrue();
    assertThat(sent).containsExactly(modded.uuid());
  }

  @Test
  void aModdedServerPlaysItWhateverTheClientsAnswered() throws Exception {
    AdaptPorts.install(ServerTier.class, ServerTier.MODDED);
    when(world.players()).thenReturn(List.of(modded, vanilla));

    FxAttach attach = drawn(() -> new FxBridge().attach(owner, entity, FxCue.of(CUE), FxKind.AESTHETIC, null));

    assertThat(attach.active()).isTrue();
    assertThat(sent).containsExactly(modded.uuid());
  }

  private static AdaptServer server() {
    AdaptServer server = mock(AdaptServer.class);
    when(server.getOnlineAdaptPlayerSnapshot()).thenReturn(List.of());
    when(server.getPlayerData(any(UUID.class))).thenReturn(Optional.empty());
    return server;
  }

  private static PlayerRef player() {
    PlayerRef player = mock(PlayerRef.class);
    UUID id = UUID.randomUUID();
    when(player.uuid()).thenReturn(id);
    return player;
  }

  private static FxAttach drawn(Supplier<FxAttach> attach) throws Exception {
    AdaptConfig config = TomlCodec.fromToml("", AdaptConfig.class);
    try (MockedStatic<AdaptConfig> configuration = mockStatic(AdaptConfig.class)) {
      configuration.when(AdaptConfig::get).thenReturn(config);
      return attach.get();
    }
  }
}

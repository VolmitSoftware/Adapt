package art.arcane.adapt.client.server;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.client.link.ClientLink;
import art.arcane.adapt.client.protocol.ClientFrame;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.ClientProtocolException;
import art.arcane.adapt.client.protocol.FeedbackKind;
import art.arcane.adapt.client.protocol.FrameCodec;
import art.arcane.adapt.client.protocol.FrameFragments;
import art.arcane.adapt.client.protocol.FrameLimits;
import art.arcane.adapt.client.protocol.ServerFrame;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestBuilds;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class ClientUiMasteryTest {
  private static final String VENOMED_EDGE = "adapt:swords/venomed_edge";

  @TempDir
  Path data;

  private final RecordingLink link = new RecordingLink();
  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;
  private ClientUiService service;

  @BeforeEach
  void start() throws ClientProtocolException {
    TestPlatform platform = TestPlatform.builder(data).menus(mock(HostMenus.class)).build();
    player = platform.player("Viewer", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class));
    AdaptPorts.install(ClientLink.class, link);
    profile = adapt.join(player);
    service = adapt.core().getClientUi();
    PlayerSkillLine line = profile.getData().getSkillLine("swords");
    line.setXp(XP.getXpForLevel(AdaptConfig.get().getMutations().getRequiredSkillLevel()) + 1D);
    line.settleWithoutRewards();
    line.setKnowledge(20L);
    service.receive(player.uuid(), FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL, TestBuilds.CLIENT)));
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aBoughtMasterySendsTheStateBackBeforeItsAnswer() throws ClientProtocolException {
    service.receive(player.uuid(), FrameCodec.encodeClient(new ClientFrame.Masterwork("swords")));
    link.frames.clear();

    service.receive(player.uuid(), FrameCodec.encodeClient(new ClientFrame.BuyMastery("swords", VENOMED_EDGE)));

    assertThat(profile.getData().getSkillLine("swords").getKnowledge()).isZero();
    List<ServerFrame.Feedback> answers = answers();
    assertThat(answers).singleElement().extracting(ServerFrame.Feedback::kind).isEqualTo(FeedbackKind.SUCCESS);
    List<ServerFrame> frames = link.frames;
    assertThat(frames.indexOf(answers.get(0))).isEqualTo(frames.size() - 1).isPositive();
  }

  @Test
  void aRefusedMasteryAnswersWithWhatBlocksIt() throws ClientProtocolException {
    link.frames.clear();

    service.receive(player.uuid(), FrameCodec.encodeClient(new ClientFrame.BuyMastery("swords", VENOMED_EDGE)));

    assertThat(profile.getData().getSkillLine("swords").getKnowledge()).isEqualTo(20L);
    assertThat(answers()).singleElement().extracting(ServerFrame.Feedback::kind).isEqualTo(FeedbackKind.FAILURE);
  }

  private List<ServerFrame.Feedback> answers() {
    List<ServerFrame.Feedback> answers = new ArrayList<>();
    for (ServerFrame frame : link.frames) {
      if (frame instanceof ServerFrame.Feedback feedback) {
        answers.add(feedback);
      }
    }
    return answers;
  }

  private static final class RecordingLink implements ClientLink {
    private final List<ServerFrame> frames = new ArrayList<>();
    private final FrameFragments.Assembler assembler = new FrameFragments.Assembler(FrameLimits.MAX_S2C_BYTES);

    @Override
    public boolean open(UUID playerId) {
      return true;
    }

    @Override
    public void send(UUID playerId, byte[] frame) {
      try {
        byte[] whole = assembler.accept(frame);
        if (whole != null) {
          frames.add(FrameCodec.decodeServer(whole, ClientProtocol.VERSION));
        }
      } catch (ClientProtocolException exception) {
        throw new AssertionError(exception);
      }
    }
  }
}

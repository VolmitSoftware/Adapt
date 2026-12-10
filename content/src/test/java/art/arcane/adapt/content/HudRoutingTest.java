package art.arcane.adapt.content;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.client.server.hud.ClientHud;
import art.arcane.adapt.client.server.hud.RecordingHudLink;
import art.arcane.adapt.client.server.hud.RecordingHudPort;
import art.arcane.adapt.content.adaptation.nether.NetherLavaStride;
import art.arcane.adapt.content.adaptation.taming.TamePackCommand;
import art.arcane.adapt.content.adaptation.taming.TameRecall;
import art.arcane.adapt.engine.notification.AdaptHud;
import art.arcane.adapt.engine.notification.HudPort;
import art.arcane.adapt.engine.notification.HudSegment;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeGameContent;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Content refusals and readouts go through the HUD, so they share the line with the pack HUD and native HUD. */
class HudRoutingTest {
  @TempDir
  Path dataFolder;

  private final RecordingHudPort port = new RecordingHudPort();
  private final RecordingHudLink link = new RecordingHudLink();
  private TestAdapt adapt;
  private FakePlayer player;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(dataFolder).build();
    platform.host().runGame(FakeGameContent.v26_3());
    adapt = TestAdapt.start(platform, new BuiltinAddon());
    AdaptPorts.install(HudPort.class, port);
    ClientHud.install(link);
    AdaptHud.start();
    player = new FakePlayer("hud", new Loc(new FakeWorld("world"), 0D, 64D, 0D));
  }

  @AfterEach
  void stop() {
    AdaptHud.stop();
    ClientHud.uninstall();
    AdaptPorts.uninstall(HudPort.class);
    adapt.close();
  }

  @Test
  void lavaStrideHungerIsAHudNotice() {
    NetherLavaStride.hungry(player);

    assertNotice();
  }

  @Test
  void recallRefusalIsAHudNotice() {
    TameRecall.Result.NO_PET.explain(player);

    assertNotice();
  }

  @Test
  void packCommandRefusalIsAHudNotice() {
    TamePackCommand.Result.NO_PET.explain(player);

    assertNotice();
  }

  private void assertNotice() {
    List<HudSegment> published = port.published();
    assertThat(published).hasSize(1);
    assertThat(published.get(0).purpose()).isEqualTo("adapt:notice");
    assertThat(published.get(0).text()).isNotBlank();
    assertThat(player.actionBars()).isEmpty();
  }
}

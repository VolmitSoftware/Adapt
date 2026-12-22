package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.HudGlyph;
import art.arcane.adapt.client.protocol.ServerFrame;
import art.arcane.adapt.client.server.hud.ClientHud;
import art.arcane.adapt.client.server.hud.RecordingHudLink;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.player.EntityExhaustionEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** While Marathoner is saving a sprint's drain its glyph is lit on the HUD; it goes out when the sprint ends. */
class AgilityMarathonerHudTest {
  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;
  private Adaptation<?> marathoner;
  private RecordingHudLink link;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Runner", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillAgility.class));
    profile = adapt.join(player);
    marathoner = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("agility").getAdaptations().stream()
        .filter(AgilityMarathoner.class::isInstance).findFirst().orElseThrow();
    player.setFoodLevel(20);
    player.setSprinting(true);
    link = new RecordingHudLink();
    ClientHud.install(link);
    link.grant(player.uuid(), ClientProtocol.HUD);
  }

  @AfterEach
  void stop() {
    ClientHud.uninstall();
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aSavingSprintLightsTheGlyphOnce() {
    profile.getData().getSkillLine("agility").setAdaptation(marathoner, 1);

    sprint();
    sprint();

    assertThat(link.frames()).filteredOn((ServerFrame frame) -> frame instanceof ServerFrame.HudStatus).singleElement()
        .isInstanceOfSatisfying(ServerFrame.HudStatus.class,
            (ServerFrame.HudStatus status) -> assertThat(status.glyph()).isEqualTo(HudGlyph.TOGGLE));
  }

  @Test
  void stoppingTheSprintPutsTheGlyphOut() {
    profile.getData().getSkillLine("agility").setAdaptation(marathoner, 1);
    sprint();

    player.setSprinting(false);
    adapt.post(new PlayerToggleSprintEvent(player, false));

    assertThat(link.frames()).last().isInstanceOf(ServerFrame.HudClear.class);
  }

  @Test
  void withoutMarathonerASprintLightsNothing() {
    sprint();

    assertThat(link.frames()).noneMatch((ServerFrame frame) -> frame instanceof ServerFrame.HudStatus);
  }

  private void sprint() {
    adapt.post(new EntityExhaustionEvent(player, EntityExhaustionEvent.Reason.SPRINT, 1F));
  }
}

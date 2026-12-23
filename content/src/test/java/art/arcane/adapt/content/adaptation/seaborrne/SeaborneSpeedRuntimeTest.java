package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.CueClients;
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

class SeaborneSpeedRuntimeTest {
  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Diver", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSeaborne.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void whereTheEntryCueIsNotAttachedAClientWithTheModSeesTheWaterGather() {
    Adaptation<?> speed = adapt.core().getAdaptServer().getSkillRegistry().getSkill("seaborne").getAdaptations().stream()
        .filter(SeaborneSpeed.class::isInstance).findFirst().orElseThrow();
    profile.getData().getSkillLine("seaborne").setAdaptation(speed, 1);
    CueClients clients = CueClients.install(adapt, player);
    clients.plain(2.5D, 61D, 2.5D);
    player.setInWater(true);

    Loc at = player.location();
    adapt.post(new PlayerMoveEvent(player, at.add(0D, 0D, -0.2D), at));

    assertThat(clients.cues(player)).containsOnlyOnce(Looks.GATHER);
  }
}

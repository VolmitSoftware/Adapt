package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The wake of a Tidecaller dash. */
class SeaborneTidecallerWakeTest {
  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Diver", 0.5D, 40D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSeaborne.class));
    AdaptPlayer profile = adapt.join(player);
    Adaptation<?> tidecaller = adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(SeaborneTidecaller.ID);
    profile.getData().getSkillLine("seaborne").setAdaptation(tidecaller, 1);
    player.setSwimming(true);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void theWakeTravelsWithTheSwimmer() {
    List<AdaptEffectEvent> wakes = new ArrayList<>();
    adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (SeaborneDeclarations.Cues.TIDE_DASH.equals(event.cue())) {
        wakes.add(event);
      }
    });

    adapt.post(new PlayerToggleSneakEvent(player, true));

    assertThat(player.velocity().lengthSquared()).isGreaterThan(0D);
    assertThat(wakes).hasSize(1);
    assertThat(wakes.getFirst().entity()).isEqualTo(player);
  }
}

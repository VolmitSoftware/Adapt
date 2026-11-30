package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Seaborne, first ability: Seafloor Survey outlines chests all around while swimming. */
class SeafloorSurveyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillSeaborne.class));
    bench.world.set(new BlockPos(-6, SignatureBench.Y - 3, 2), FakeBlockState.of("chest"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theSecondLevelOutlinesAChestBehindYouUnderwater() {
    SeafloorSurvey survey = learn(2);
    bench.player.setInWater(true);

    survey.onTick();
    bench.advance(2);

    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theFirstLevelOutlinesNoChests() {
    SeafloorSurvey survey = learn(1);
    bench.player.setInWater(true);

    survey.onTick();
    bench.advance(2);

    assertThat(bench.player.heardSounds()).isEmpty();
  }

  @Test
  void onDryLandNothingHappens() {
    SeafloorSurvey survey = learn(3);

    survey.onTick();
    bench.advance(2);

    assertThat(bench.player.heardSounds()).isEmpty();
  }

  private SeafloorSurvey learn(int level) {
    bench.ability("discovery", "seaborne", AbilitySlot.FIRST, level);
    return bench.handler("discovery", "seaborne", AbilitySlot.FIRST, SeafloorSurvey.class);
  }
}

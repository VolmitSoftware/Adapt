package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Axes, first ability: Timber Survey pays a bounty for each new wood felled. */
class TimberSurveyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillAxes.class));
    bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theFirstLogOfANewWoodPaysHalfABountyAtTheFirstLevel() {
    learn(1);

    fell(2, "birch_log");

    assertThat(bench.player.totalExperience()).isEqualTo(15);
  }

  @Test
  void theTopLevelPaysTheWholeBountyOncePerWood() {
    learn(3);

    fell(2, "birch_log");
    fell(3, "birch_log");

    assertThat(bench.player.totalExperience()).isEqualTo(30);
  }

  @Test
  void theSurveyPointsAtNearbyUnfelledWood() {
    TimberSurvey survey = learn(1);
    bench.world.set(new BlockPos(8, SignatureBench.Y, 0), FakeBlockState.of("spruce_log"));

    assertThat(survey.nearestUnfelled(bench.player, art.arcane.adapt.engine.player.PlayerApi.profile(bench.profile)))
        .isNotNull();
  }

  private TimberSurvey learn(int level) {
    bench.ability("discovery", "axes", AbilitySlot.FIRST, level);
    return bench.handler("discovery", "axes", AbilitySlot.FIRST, TimberSurvey.class);
  }

  private void fell(int x, String log) {
    bench.world.set(new BlockPos(x, SignatureBench.Y, 0), FakeBlockState.of(log));
    bench.breakBlock(bench.world.blockAt(x, SignatureBench.Y, 0));
  }
}

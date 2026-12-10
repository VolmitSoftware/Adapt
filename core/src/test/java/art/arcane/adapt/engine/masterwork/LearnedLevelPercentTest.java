package art.arcane.adapt.engine.masterwork;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.engine.player.EnginePlayerProfile;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.value.Id;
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

class LearnedLevelPercentTest {
  private static final Id AXES = Id.adapt("axes");

  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer runtime;
  private EnginePlayerProfile profile;
  private Adaptation<?> chop;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Smith", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillAxes.class));
    runtime = adapt.join(player);
    profile = PlayerApi.directory().require(player);
    chop = adapt.core().getAdaptServer().getSkillRegistry().getSkill("axes").getAdaptations().stream()
        .filter((Adaptation<?> candidate) -> candidate.getId().equals(Id.adapt("axe/chop")))
        .findFirst().orElseThrow();
    profile.skill(AXES).setLevel(AdaptConfig.get().getMutations().getRequiredSkillLevel());
    runtime.getData().getSkillLine("axes").setAdaptation(chop, 1);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aPlainPlayerReadsTheLearnedLevelOnBothPaths() {
    double learned = chop.getLevelPercent(1);

    assertThat(chop.getLearnedLevelPercent(player)).isEqualTo(learned);
    assertThat(chop.getLevelPercent(chop.getActiveLevel(player))).isEqualTo(learned);
  }

  @Test
  void aMasterworkRaisesTheEffectPercentButNotTheLearnedPercent() {
    assertThat(chop.getMaxLevel()).isGreaterThanOrEqualTo(2);
    profile.masterwork(AXES);

    assertThat(chop.getLevelPercent(chop.getActiveLevel(player))).isEqualTo(chop.getLevelPercent(2));
    assertThat(chop.getLearnedLevelPercent(player)).isEqualTo(chop.getLevelPercent(1));
  }
}

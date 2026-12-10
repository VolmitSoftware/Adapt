package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.kinetics.KineticsRubberSoul;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.engine.world.AdaptPlayer;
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

/** A brew reads its parent adaptation at the level the parent acts at, masterwork bonus included. */
class BrewsParentLevelMasterworkTest {
  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Brewer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillKinetics.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedParentLendsItsBrewTheRaisedLevel() {
    Adaptation<?> soul = adapt.core().getAdaptServer().getSkillRegistry().getSkill("kinetics").getAdaptations()
        .stream().filter((Adaptation<?> adaptation) -> adaptation instanceof KineticsRubberSoul).findFirst()
        .orElseThrow();
    profile.getData().getSkillLine("kinetics").setAdaptation(soul, soul.getMaxLevel());
    assertThat(Brews.parentLevel(soul, player)).isEqualTo(soul.getMaxLevel());

    profile.getData().addMasterwork(SkillKinetics.ID);

    int raised = soul.getMaxLevel() + AdaptConfig.get().getMasterwork().getBonusLevels();
    assertThat(soul.getActiveLevel(player)).isEqualTo(raised);
    assertThat(Brews.parentLevel(soul, player)).isEqualTo(raised);
  }
}

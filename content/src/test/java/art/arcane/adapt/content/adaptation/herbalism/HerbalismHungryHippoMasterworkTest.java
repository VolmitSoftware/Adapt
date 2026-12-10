package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.testkit.FakeItem;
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

class HerbalismHungryHippoMasterworkTest {
  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;
  private int maxLevel;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.start(platform, List.of(SkillHerbalism.class));
    player = platform.player("Herbalist", 0.5D, 61D, 0.5D);
    profile = adapt.join(player);
    Adaptation<?> hippo = adapt.core().getAdaptServer().getSkillRegistry().getSkill("herbalism").getAdaptations()
        .stream().filter((Adaptation<?> adaptation) -> adaptation instanceof HerbalismHungryHippo).findFirst()
        .orElseThrow();
    maxLevel = hippo.getMaxLevel();
    profile.getData().getSkillLine("herbalism").setAdaptation(hippo, maxLevel);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedHippoFeedsNoMorePerMealThanItsLearnedLevel() {
    assertThat(foodFromOneMeal()).isEqualTo(2 + maxLevel);

    profile.getData().addMasterwork(SkillHerbalism.ID);

    assertThat(foodFromOneMeal()).isEqualTo(2 + maxLevel);
  }

  @Test
  void aMasterworkedHippoBelowMaxFeedsAtItsRaisedLevel() {
    profile.getData().getSkillLine("herbalism").setAdaptation(hippo(), 1);
    profile.getData().addMasterwork(SkillHerbalism.ID);

    assertThat(hippo().getActiveLevel(player)).isEqualTo(2);
    assertThat(foodFromOneMeal()).isEqualTo(2 + 2);
  }

  private Adaptation<?> hippo() {
    return adapt.core().getAdaptServer().getSkillRegistry().getSkill("herbalism").getAdaptations().stream()
        .filter((Adaptation<?> adaptation) -> adaptation instanceof HerbalismHungryHippo).findFirst().orElseThrow();
  }

  private int foodFromOneMeal() {
    player.setFoodLevel(0);
    player.setSaturation(0F);
    adapt.post(new PlayerItemConsumeEvent(player, FakeItem.of("bread"), Hand.MAIN_HAND, FakeItem.empty()));
    return player.foodLevel();
  }
}

package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Masterwork keeps Burrow's hunger cost and food reserve; its perk is the shaft spring. */
class ExcavationBurrowMasterworkTest {
  @TempDir
  Path data;

  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private ExcavationBurrow burrow;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    platform.items().durability("iron_shovel", 250);
    world = platform.world();
    player = platform.player("Digger", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_shovel", 250));
    adapt = TestAdapt.start(platform, List.of(SkillExcavation.class));
    profile = adapt.join(player);
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("excavation");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof ExcavationBurrow found) {
        burrow = found;
        profile.getData().getSkillLine("excavation").setAdaptation(found, 1);
      }
    }
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aBurrowCostsTheConfiguredHungerMasterworkedOrNot(boolean masterworked) {
    if (masterworked) {
      masterwork();
    }
    player.setFoodLevel(20);

    burrow();

    assertThat(profile.getData().getStat("excavation.burrow.burrows-dug")).isEqualTo(1D);
    assertThat(player.foodLevel()).isEqualTo(20 - burrow.getConfig().hungerCost);
  }

  @Test
  void theFoodReserveStillRefusesAMasterworkedBurrow() {
    masterwork();
    assertThat(PlayerPreferences.set(burrow, profile, ExcavationBurrow.FOOD_RESERVE, CommonPreferences.Toggle.ON)).isTrue();
    player.setFoodLevel(8);

    burrow();

    assertThat(profile.getData().getStat("excavation.burrow.burrows-dug")).isZero();
    assertThat(player.foodLevel()).isEqualTo(8);
  }

  private void masterwork() {
    PlayerProfile owner = AdaptApi.players().require(player);
    owner.skill(SkillExcavation.ID).setLevel(100);
    owner.masterwork(SkillExcavation.ID);
    assertThat(burrow.masterworked(player)).isTrue();
  }

  private void burrow() {
    world.set(0, 59, 0, "dirt");
    world.set(0, 58, 0, "dirt");
    world.set(0, 57, 0, "stone");
    BlockRef ground = world.set(0, 60, 0, "dirt").blockAt(0, 60, 0);
    player.setSneaking(true);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), ground, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}

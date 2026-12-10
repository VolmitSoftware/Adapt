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

/** Masterwork keeps Earth Mover's hunger cost and food reserve; its perk is the clod cooldown cut. */
class ExcavationEarthMoverMasterworkTest {
  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private ExcavationEarthMover mover;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    platform.items().durability("iron_shovel", 250);
    FakeWorld world = platform.world();
    world.set(0, 60, 0, "dirt");
    world.set(0, 59, 0, "dirt");
    player = platform.player("Digger", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_shovel", 250));
    adapt = TestAdapt.start(platform, List.of(SkillExcavation.class));
    profile = adapt.join(player);
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("excavation");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof ExcavationEarthMover found) {
        mover = found;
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
  void aWaveCostsTheConfiguredHungerMasterworkedOrNot(boolean masterworked) {
    if (masterworked) {
      masterwork();
    }
    player.setFoodLevel(20);

    wave();

    assertThat(profile.getData().getStat("excavation.earth-mover.waves-unleashed")).isEqualTo(1D);
    assertThat(player.foodLevel()).isEqualTo(20 - mover.getConfig().hungerCost);
  }

  @Test
  void theFoodReserveStillRefusesAMasterworkedWave() {
    masterwork();
    assertThat(PlayerPreferences.set(mover, profile, ExcavationEarthMover.FOOD_RESERVE, CommonPreferences.Toggle.ON)).isTrue();
    player.setFoodLevel(9);

    wave();

    assertThat(profile.getData().getStat("excavation.earth-mover.waves-unleashed")).isZero();
    assertThat(player.foodLevel()).isEqualTo(9);
  }

  private void masterwork() {
    PlayerProfile owner = AdaptApi.players().require(player);
    owner.skill(SkillExcavation.ID).setLevel(100);
    owner.masterwork(SkillExcavation.ID);
    assertThat(mover.masterworked(player)).isTrue();
  }

  private void wave() {
    player.setSneaking(true);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}

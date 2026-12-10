package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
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

/** A masterworked Shockwave Clap pays the same hunger and honours the same reserve as an unmasterworked one. */
class UnarmedShockwaveClapMasterworkTest {
  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> unarmed;
  private UnarmedShockwaveClap clap;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Brawler", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillUnarmed.class));
    profile = adapt.join(player);
    unarmed = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("unarmed");
    clap = (UnarmedShockwaveClap) unarmed.getAdaptations().stream().filter(UnarmedShockwaveClap.class::isInstance)
        .findFirst().orElseThrow();
    profile.getData().getSkillLine("unarmed").setAdaptation(clap, 1);
    player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void anUnmasterworkedClapCostsItsHunger() {
    player.setFoodLevel(20);

    clap();

    assertThat(player.foodLevel()).isEqualTo(20 - clap.getConfig().hungerCost);
  }

  @Test
  void aMasterworkedClapCostsTheSameHunger() {
    masterwork();
    player.setFoodLevel(20);

    clap();

    assertThat(profile.getData().getStat("unarmed.shockwave-clap.claps")).isEqualTo(1D);
    assertThat(player.foodLevel()).isEqualTo(20 - clap.getConfig().hungerCost);
  }

  @Test
  void theHungerReserveHoldsAMasterworkedClapBack() {
    masterwork();
    assertThat(PlayerPreferences.set(clap, profile, UnarmedPreferences.HUNGER, UnarmedPreferences.Reserve.TEN)).isTrue();
    player.setFoodLevel(11);

    clap();

    assertThat(player.foodLevel()).isEqualTo(11);
    assertThat(profile.getData().getStat("unarmed.shockwave-clap.claps")).isZero();
  }

  private void clap() {
    adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, FakeItem.of("air"), null,
        null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("unarmed");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), unarmed)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}

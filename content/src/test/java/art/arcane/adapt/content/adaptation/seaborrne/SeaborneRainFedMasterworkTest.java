package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.event.player.EntityExhaustionEvent;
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
import static org.assertj.core.api.Assertions.within;

/** A masterworked Rain-Fed still pays for regeneration and the Hunger effect, and heals slowly while wet instead. */
class SeaborneRainFedMasterworkTest {
  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;
  private Skill<?> seaborne;
  private SeaborneRainFed fed;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Diver", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSeaborne.class));
    profile = adapt.join(player);
    seaborne = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("seaborne");
    fed = seaborne.getAdaptations().stream().filter(SeaborneRainFed.class::isInstance).map(SeaborneRainFed.class::cast)
        .findFirst().orElseThrow();
    profile.getData().getSkillLine("seaborne").setAdaptation(fed, 1);
    player.setInWater(true);
    player.setFoodLevel(20);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedSwimmerStillPaysForRegenerationAndTheHungerEffect() {
    masterwork();

    assertThat(exhaust(EntityExhaustionEvent.Reason.REGEN)).isEqualTo(6F);
    assertThat(exhaust(EntityExhaustionEvent.Reason.HUNGER_EFFECT)).isEqualTo(6F);
    assertThat(exhaust(EntityExhaustionEvent.Reason.SWIM)).isZero();
  }

  @Test
  void aMasterworkedSwimmerHealsTwoHealthAMinuteWhileWet() {
    masterwork();
    player.setHealth(10D);

    for (int second = 0; second < 60; second++) {
      fed.refill(player, System.currentTimeMillis(), 1D);
    }

    assertThat(player.health()).isCloseTo(12D, within(1.0E-6D));
  }

  @Test
  void anUnmasterworkedSwimmerDoesNotHeal() {
    player.setHealth(10D);

    for (int second = 0; second < 60; second++) {
      fed.refill(player, System.currentTimeMillis(), 1D);
    }

    assertThat(player.health()).isEqualTo(10D);
  }

  @Test
  void aMasterworkedPlayerDoesNotHealOnceDry() {
    masterwork();
    profile.getData().getSkillLine("seaborne").setAdaptation(fed, 5);
    player.setHealth(10D);
    fed.refill(player, System.currentTimeMillis(), 1D);
    player.setInWater(false);
    double before = player.health();

    for (int second = 0; second < 10; second++) {
      fed.refill(player, System.currentTimeMillis(), 1D);
    }

    assertThat(player.health()).isEqualTo(before);
  }

  private float exhaust(EntityExhaustionEvent.Reason reason) {
    return adapt.post(new EntityExhaustionEvent(player, reason, 6F)).exhaustion();
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("seaborne");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), seaborne)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}

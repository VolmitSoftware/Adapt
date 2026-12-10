package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Vec3;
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

/** A masterworked Hydro Jet costs the configured hunger and pushes harder instead. */
class SeaborneHydroJetMasterworkTest {
  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;
  private Skill<?> seaborne;
  private SeaborneHydroJet jet;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Swimmer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSeaborne.class));
    profile = adapt.join(player);
    seaborne = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("seaborne");
    jet = seaborne.getAdaptations().stream().filter(SeaborneHydroJet.class::isInstance).map(SeaborneHydroJet.class::cast)
        .findFirst().orElseThrow();
    profile.getData().getSkillLine("seaborne").setAdaptation(jet, 1);
    player.setInWater(true);
    player.setSwimming(true);
    player.setFoodLevel(20);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedJetCostsTheSameHungerAsAnUnmasterworkedOne() {
    float unmasterworked = jetOnce().exhaustion;
    masterwork();

    float masterworked = jetOnce().exhaustion;

    assertThat(unmasterworked).isEqualTo((float) jet.getConfig().hungerCost);
    assertThat(masterworked).isEqualTo(unmasterworked);
  }

  @Test
  void aMasterworkedJetPushesAQuarterHarderThanAnUnmasterworkedOneAtItsLevel() {
    masterwork();
    int level = jet.getActiveLevel(player);
    double masterworked = jetOnce().speed;
    assertThat(SkillMasterworks.unmasterwork(profile.getData(), SkillSeaborne.ID)).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);
    profile.getData().getSkillLine("seaborne").setAdaptation(jet, level);

    double unmasterworked = jetOnce().speed;

    assertThat(unmasterworked).isGreaterThan(0D);
    assertThat(masterworked).isCloseTo(unmasterworked * 1.25D, within(1.0E-9D));
  }

  @Test
  void aMasterworkedJetStillHonoursTheFoodReserve() {
    masterwork();
    player.setFoodLevel(0);

    Jet result = jetOnce();

    assertThat(result.speed).isZero();
    assertThat(result.exhaustion).isZero();
  }

  private Jet jetOnce() {
    player.setVelocity(Vec3.ZERO);
    player.setExhaustion(0F);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    adapt.post(new PlayerToggleSneakEvent(player, false));
    return new Jet(player.exhaustion(), player.velocity().length());
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("seaborne");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), seaborne)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }

  private record Jet(float exhaustion, double speed) {
  }
}

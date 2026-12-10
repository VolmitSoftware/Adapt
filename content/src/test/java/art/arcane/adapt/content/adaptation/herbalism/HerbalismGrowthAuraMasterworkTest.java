package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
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

/**
 * A masterworked Growth Aura pulse charges the same food per age step and reaches farther instead. The pulse plan is
 * what the growth pulses spend food from and sample inside, so it is checked directly.
 */
class HerbalismGrowthAuraMasterworkTest {
  private static final int LEVEL = 3;

  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;
  private Skill<?> herbalism;
  private HerbalismGrowthAura aura;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Gardener", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillHerbalism.class));
    profile = adapt.join(player);
    herbalism = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("herbalism");
    for (Adaptation<?> adaptation : herbalism.getAdaptations()) {
      if (adaptation instanceof HerbalismGrowthAura found) {
        aura = found;
        profile.getData().getSkillLine("herbalism").setAdaptation(adaptation, LEVEL);
      }
    }
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedPulseCostsTheSameFoodPerStep() {
    HerbalismGrowthPulses.Pulse plain = aura.plan(player, LEVEL);
    masterwork();

    HerbalismGrowthPulses.Pulse masterworked = aura.plan(player, LEVEL);

    assertThat(plain.foodCost()).isPositive();
    assertThat(masterworked.foodCost()).isEqualTo(plain.foodCost());
  }

  @Test
  void aMasterworkedPulseReachesAQuarterFarther() {
    HerbalismGrowthPulses.Pulse plain = aura.plan(player, LEVEL);
    masterwork();

    HerbalismGrowthPulses.Pulse masterworked = aura.plan(player, LEVEL);

    assertThat(masterworked.radius()).isCloseTo(plain.radius() * 1.25D, within(1.0E-9D));
    assertThat(masterworked.samples()).isEqualTo(HerbalismGrowthPulses.sampleCountForRadius(masterworked.radius()));
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("herbalism");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), herbalism)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}

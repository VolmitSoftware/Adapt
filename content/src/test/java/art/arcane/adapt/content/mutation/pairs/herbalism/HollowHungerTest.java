package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Herbalism leading Hunter, third ability: Hollow Hunger lets Blood Frenzy read the missing food as a wound. */
class HollowHungerTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakePlayer player;
  private BloodFrenzy blood;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillHunter.class));
    player = bench.player;
    player.setHealth(player.maxHealth());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("herbalism", "hunter", AbilitySlot.THIRD, level);
    blood = bench.upgrade("hunter", BloodFrenzy.class, 1);
    bench.upgrade("herbalism", IronStomach.class, 1);
  }

  /** The scale of a frenzy started now at the player's real health. */
  private double frenzyScale() {
    blood.frenzy(player, player.health() / player.maxHealth(), BloodFrenzy.Cause.ABILITY, false);
    return blood.lastGrant(player).scale();
  }

  @Test
  void anEmptiedStomachAtFullHealthGrowsTheFrenzyAtLevelOne() {
    learn(1);
    player.setFoodLevel(6);

    double scale = frenzyScale();

    assertThat(scale).isCloseTo(blood.getScale(1, 1D - 0.7D * 0.8D), within(1e-9));
    assertThat(scale).isGreaterThan(blood.getScale(1, 1D));
  }

  @Test
  void theLargerOfHealthAndFoodWins() {
    learn(1);
    player.setFoodLevel(18);
    player.setHealth(player.maxHealth() * 0.2D);

    double scale = frenzyScale();

    assertThat(scale).isCloseTo(blood.getScale(1, 0.2D), within(1e-9));
  }

  @Test
  void theFoodShareIsCappedAtSeventyPercent() {
    learn(3);
    player.setFoodLevel(0);

    double scale = frenzyScale();

    assertThat(scale).isCloseTo(blood.getScale(1, 0.3D), within(1e-9));
  }

  @Test
  void theFactorRisesWithLevel() {
    learn(1);
    player.setFoodLevel(6);
    HollowHunger hollow = bench.handler("herbalism", "hunter", AbilitySlot.THIRD, HollowHunger.class);
    double first = hollow.missing(player);
    bench.kit.learn("herbalism", "hunter", AbilitySlot.THIRD, 3);

    assertThat(first).isCloseTo(0.56D, within(1e-9));
    assertThat(hollow.missing(player)).isCloseTo(0.7D, within(1e-9));
  }

  @Test
  void wildVigorFoodLowersTheFoodWound() {
    learn(1);
    bench.kit.learn("herbalism", "hunter", AbilitySlot.FIRST, 3);
    player.setFoodLevel(6);
    HollowHunger hollow = bench.handler("herbalism", "hunter", AbilitySlot.THIRD, HollowHunger.class);
    double before = hollow.missing(player);

    blood.frenzy(player, 1D, BloodFrenzy.Cause.ABILITY, true);

    assertThat(player.foodLevel()).isEqualTo(9);
    assertThat(hollow.missing(player)).isLessThan(before);
  }

  @Test
  void withoutIronStomachTheFoodIsNoWound() {
    bench.ability("herbalism", "hunter", AbilitySlot.THIRD, 1);
    blood = bench.upgrade("hunter", BloodFrenzy.class, 1);
    player.setFoodLevel(6);

    double scale = frenzyScale();

    assertThat(scale).isCloseTo(blood.getScale(1, 1D), within(1e-9));
  }
}

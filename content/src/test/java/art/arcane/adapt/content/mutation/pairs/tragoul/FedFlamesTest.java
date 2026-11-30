package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Nether, third ability: Fed Flames drains burning attackers harder. */
class FedFlamesTest {
  @TempDir
  Path data;

  private ThornsHitsBench hits;

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillNether.class, "nether");
  }

  @AfterEach
  void stop() {
    hits.close();
  }

  /** Spends Crimson Tide's own Thorns wait, so the next hit shows only the drain of 1 and this ability. */
  private void spendTideThorns() {
    hits.struck(hits.zombie(-6.5D), 6D);
  }

  @Test
  void aBurningAttackerIsDrainedHarderAndBurnsLonger() {
    hits.learn(AbilitySlot.THIRD, 1);
    hits.tide(1);
    FakeLiving attacker = hits.zombie(2.5D);
    attacker.setFireTicks(20);
    spendTideThorns();

    hits.struck(attacker, 6D);

    assertThat(attacker.damageTaken()).isCloseTo(1D + 0.5D, within(1.0E-9D));
    assertThat(attacker.fireTicks()).isEqualTo(60);
  }

  @Test
  void theTopLevelDoublesTheDrain() {
    hits.learn(AbilitySlot.THIRD, 3);
    hits.tide(1);
    FakeLiving attacker = hits.zombie(2.5D);
    attacker.setFireTicks(20);
    spendTideThorns();

    hits.struck(attacker, 6D);

    assertThat(attacker.damageTaken()).isCloseTo(2D, within(1.0E-9D));
    assertThat(attacker.fireTicks()).isEqualTo(100);
  }

  @Test
  void anUnburntAttackerIsDrainedAsUsual() {
    hits.learn(AbilitySlot.THIRD, 3);
    hits.tide(1);
    FakeLiving attacker = hits.zombie(2.5D);
    spendTideThorns();

    hits.struck(attacker, 6D);

    assertThat(attacker.damageTaken()).isCloseTo(1D, within(1.0E-9D));
    assertThat(attacker.fireTicks()).isZero();
  }
}

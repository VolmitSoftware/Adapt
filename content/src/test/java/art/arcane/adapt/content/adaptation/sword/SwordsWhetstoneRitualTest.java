package art.arcane.adapt.content.adaptation.sword;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class SwordsWhetstoneRitualTest {
  @Test
  void sharpnessDamageMatchesStrengthParityPerTier() {
    assertThat(SwordsWhetstoneRitual.sharpnessDamage(0)).isCloseTo(3.0D, within(1.0E-9));
    assertThat(SwordsWhetstoneRitual.sharpnessDamage(1)).isCloseTo(6.0D, within(1.0E-9));
    assertThat(SwordsWhetstoneRitual.sharpnessDamage(2)).isCloseTo(9.0D, within(1.0E-9));
  }

  @Test
  void buffAmplifierAddsOneTierPerLevel() {
    assertThat(SwordsWhetstoneRitual.buffAmplifier(0D, 1D, 1)).isEqualTo(0);
    assertThat(SwordsWhetstoneRitual.buffAmplifier(0D, 1D, 2)).isEqualTo(1);
    assertThat(SwordsWhetstoneRitual.buffAmplifier(0D, 1D, 3)).isEqualTo(2);
  }

  @Test
  void buffAmplifierClampsAtZero() {
    assertThat(SwordsWhetstoneRitual.buffAmplifier(-5D, 1D, 1)).isEqualTo(0);
    assertThat(SwordsWhetstoneRitual.buffAmplifier(-5D, 1D, 3)).isEqualTo(0);
  }

  @Test
  void buffDurationTicksClampsToPositiveFloor() {
    assertThat(SwordsWhetstoneRitual.buffDurationTicks(0D, 0D, 1)).isEqualTo(40);
    assertThat(SwordsWhetstoneRitual.buffDurationTicks(-500D, 0D, 3)).isEqualTo(40);
    assertThat(SwordsWhetstoneRitual.buffDurationTicks(-1.0E6D, -1.0E6D, 3)).isPositive();
  }

  @Test
  void defaultsAreThreeLevelsOfThirtySecondsAndOneSharpnessEach() {
    SwordsWhetstoneRitual.Config config = new SwordsWhetstoneRitual.Config();
    assertThat(config.maxLevel).isEqualTo(3);
    for (int level = 1; level <= 3; level++) {
      assertThat(SwordsWhetstoneRitual.buffAmplifier(config.strengthBase, config.strengthPerLevel, level)).isEqualTo(level - 1);
      assertThat(SwordsWhetstoneRitual.buffDurationTicks(config.durationTicksBase, config.durationTicksPerLevel, level)).isEqualTo(600 * level);
    }
  }
}

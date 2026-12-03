package art.arcane.adapt.content.skill;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SkillBrewingDrinkXpTest {
  @Test
  void aLengthenedPotionPaysNoMoreThanTheCappedEffectPower() {
    double plain = SkillBrewing.drinkXp(100D, 0.4D, 0D, 100D, false);
    double lengthened = SkillBrewing.drinkXp(100D, 0.4D, 960D, 100D, false);

    assertThat(plain).isEqualTo(110D);
    assertThat(lengthened).isEqualTo(150D);
  }

  @Test
  void effectPowerUnderTheCapCountsInFull() {
    assertThat(SkillBrewing.drinkXp(100D, 0.4D, 50D, 100D, true)).isEqualTo(140D);
  }

  @Test
  void theDefaultCapIsOneHundred() {
    assertThat(new SkillBrewing.Config().drinkEffectPowerCap).isEqualTo(100D);
  }
}

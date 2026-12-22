package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class AgilityRollLandingTest {
  @Test
  void aStraightDownLandingRollsWhereThePlayerLooks() {
    Vec3 direction = AgilityRollLanding.rollDirection(new Vec3(0D, -3D, 0D), new Vec3(0.6D, -0.8D, 0D));

    assertThat(direction.x()).isCloseTo(1D, within(1.0E-9D));
    assertThat(direction.y()).isZero();
  }

  @Test
  void aRunningLandingRollsAlongTheRun() {
    Vec3 direction = AgilityRollLanding.rollDirection(new Vec3(0D, -1D, 0.4D), new Vec3(1D, 0D, 0D));

    assertThat(direction.z()).isCloseTo(1D, within(1.0E-9D));
  }

  @Test
  void absorbedIsClampedToCapWhenHungerRoundingWouldOvershoot() {
    AgilityRollLanding.RollAbsorption absorption = AgilityRollLanding.computeRollAbsorption(10D, 0.65D, 0.65D, 20);

    assertThat(absorption.hungerCost()).isEqualTo(5);
    assertThat(absorption.absorbed()).isEqualTo(6.5D, within(1.0E-9D));
  }

  @Test
  void absorbedStaysProportionalWhenFoodIsTheLimit() {
    AgilityRollLanding.RollAbsorption absorption = AgilityRollLanding.computeRollAbsorption(10D, 0.8D, 1.4D, 2);

    assertThat(absorption.hungerCost()).isEqualTo(2);
    assertThat(absorption.absorbed()).isEqualTo(2D / 1.4D, within(1.0E-9D));
  }

  @Test
  void zeroFoodAbsorbsNothing() {
    AgilityRollLanding.RollAbsorption absorption = AgilityRollLanding.computeRollAbsorption(10D, 0.65D, 0.65D, 0);

    assertThat(absorption.hungerCost()).isZero();
    assertThat(absorption.absorbed()).isZero();
  }

  @Test
  void zeroDamageAbsorbsNothing() {
    AgilityRollLanding.RollAbsorption absorption = AgilityRollLanding.computeRollAbsorption(0D, 0.8D, 1.4D, 20);

    assertThat(absorption.hungerCost()).isZero();
    assertThat(absorption.absorbed()).isZero();
  }

  @Test
  void sneakPressedMidFallArmsTheRollWithoutAServerSideVelocitySignal() {
    boolean descending = AgilityRollLanding.isDescending(0D, -0.08D, null, null, 6.2D);

    assertThat(descending).isTrue();
    assertThat(AgilityRollLanding.shouldRecordRollInput(true, false, false, false, descending)).isTrue();
  }

  @Test
  void descentIsDetectedFromVelocityOrMovementDeltaOrFallDistance() {
    assertThat(AgilityRollLanding.isDescending(-0.4D, -0.08D, null, null, 0D)).isTrue();
    assertThat(AgilityRollLanding.isDescending(0D, -0.08D, 71D, 70D, 0D)).isTrue();
    assertThat(AgilityRollLanding.isDescending(0D, -0.08D, 70D, 71D, 0D)).isFalse();
    assertThat(AgilityRollLanding.isDescending(0.42D, -0.08D, 70D, 70.42D, 0D)).isFalse();
  }

  @Test
  void groundedOrAssistedFlightNeverArmsTheRoll() {
    assertThat(AgilityRollLanding.shouldRecordRollInput(false, false, false, false, true)).isFalse();
    assertThat(AgilityRollLanding.shouldRecordRollInput(true, true, false, false, true)).isFalse();
    assertThat(AgilityRollLanding.shouldRecordRollInput(true, false, true, false, true)).isFalse();
    assertThat(AgilityRollLanding.shouldRecordRollInput(true, false, false, true, true)).isFalse();
    assertThat(AgilityRollLanding.shouldRecordRollInput(true, false, false, false, false)).isFalse();
  }

  @Test
  void inputWindowGivesAtLeastEightTicksAtTheFirstLevelAndWidensWithLevels() {
    AgilityRollLanding.Config config = new AgilityRollLanding.Config();
    long firstLevel = AgilityRollLanding.inputWindowMillis(config.inputWindowMillisBase, config.inputWindowMillisFactor, 0.2D, 1D);
    long maxLevel = AgilityRollLanding.inputWindowMillis(config.inputWindowMillisBase, config.inputWindowMillisFactor, 1D, 1D);

    assertThat(firstLevel).isGreaterThanOrEqualTo(400L);
    assertThat(maxLevel).isGreaterThan(firstLevel);
  }

  @Test
  void absorbedNeverExceedsCapAndHungerNeverExceedsFood() {
    double[] damages = {0.5D, 1D, 4D, 10D, 25D, 100D};
    double[] reductions = {0.22D, 0.5D, 0.65D, 0.8D};
    double[] hungerRates = {0.1D, 0.65D, 1.4D, 2.3D};
    int[] foodLevels = {0, 1, 3, 7, 20};

    for (double damage : damages) {
      for (double reduction : reductions) {
        for (double hungerPerDamage : hungerRates) {
          for (int foodLevel : foodLevels) {
            AgilityRollLanding.RollAbsorption absorption =
                AgilityRollLanding.computeRollAbsorption(damage, reduction, hungerPerDamage, foodLevel);
            double cap = damage * reduction;

            assertThat(absorption.absorbed()).isLessThanOrEqualTo(cap + 1.0E-9D);
            assertThat(absorption.absorbed()).isGreaterThanOrEqualTo(0D);
            assertThat(absorption.hungerCost()).isBetween(0, foodLevel);
          }
        }
      }
    }
  }
}

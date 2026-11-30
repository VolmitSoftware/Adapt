package art.arcane.adapt.engine.xp;

import art.arcane.adapt.AdaptTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class CurvesTest extends AdaptTestBase {
  private static final double MAX_ERROR = 0.000001;

  @Test
  @DisplayName("analytic inverses recover the level that produced the xp")
  void analyticInversesRoundTrip() {
    assertRoundTrips(Curves.ADAPT_BALANCED);
    assertRoundTrips(Curves.LINEAR_EXPONENTIAL_1);
    assertRoundTrips(Curves.LINEAR_STEP_10);
  }

  @Test
  @DisplayName("linear step 10 costs 100 for level 1 and 10 more per level after")
  void linearStep10CostsRiseByTen() {
    NewtonCurve curve = Curves.LINEAR_STEP_10.getCurve();
    assertThat(curve.getXPForLevel(1)).isCloseTo(100D, within(MAX_ERROR));
    assertThat(curve.getXPForLevel(2)).isCloseTo(210D, within(MAX_ERROR));
    assertThat(curve.getXPForLevel(3)).isCloseTo(330D, within(MAX_ERROR));
    assertThat(curve.getXPForLevel(4)).isCloseTo(460D, within(MAX_ERROR));
    for (int level = 1; level <= 100; level++) {
      double xp = curve.getXPForLevel(level);
      assertThat(curve.computeLevelForXP(xp, MAX_ERROR)).isCloseTo(level, within(MAX_ERROR));
      double cost = curve.getXPForLevel(level) - curve.getXPForLevel(level - 1);
      assertThat(cost).isCloseTo(90D + 10D * level, within(MAX_ERROR));
    }
  }

  @Test
  @DisplayName("linear exponential 2 and 3 resolve levels through bisection")
  void linearExponentialFamiliesRoundTrip() {
    assertRoundTrips(Curves.LINEAR_EXPONENTIAL_2);
    assertRoundTrips(Curves.LINEAR_EXPONENTIAL_3);
  }

  @Test
  @DisplayName("XL100L7 sits between XL80L7 and XL160L7")
  void xl100SitsInsideItsFamilyOrdering() {
    for (int level = 1; level <= 100; level += 9) {
      double below = Curves.XL80L7.getCurve().getXPForLevel(level);
      double middle = Curves.XL100L7.getCurve().getXPForLevel(level);
      double above = Curves.XL160L7.getCurve().getXPForLevel(level);
      assertThat(middle).isGreaterThan(below);
      assertThat(middle).isLessThan(above);
    }
  }

  private void assertRoundTrips(Curves family) {
    NewtonCurve curve = family.getCurve();
    for (int level = 1; level <= 100; level++) {
      double xp = curve.getXPForLevel(level);
      double recovered = curve.computeLevelForXP(xp, MAX_ERROR);
      assertThat(recovered)
          .as("%s level %d", family.name(), level)
          .isCloseTo(level, within(0.05));
    }
  }
}

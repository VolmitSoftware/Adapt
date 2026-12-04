package art.arcane.adapt.content.adaptation.nether;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NetherCrimsonFeastStackTest {
  @Test
  void mealAddsOntoRemainingFireResistance() {
    assertThat(NetherCrimsonFeast.stackedResistTicks(100, 200, 6000)).isEqualTo(300);
  }

  @Test
  void stackStopsAtTheCap() {
    assertThat(NetherCrimsonFeast.stackedResistTicks(5900, 200, 6000)).isEqualTo(6000);
  }

  @Test
  void stackNeverFallsBelowTheMealItself() {
    assertThat(NetherCrimsonFeast.stackedResistTicks(100, 200, 50)).isEqualTo(200);
  }
}

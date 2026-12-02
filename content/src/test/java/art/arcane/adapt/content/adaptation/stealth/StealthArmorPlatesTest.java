package art.arcane.adapt.content.adaptation.stealth;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StealthArmorPlatesTest {
  @Test
  void platesFollowTheShareOfTheLayerThatIsBuilt() {
    assertThat(StealthArmorLayer.plates(0D, 8D)).isZero();
    assertThat(StealthArmorLayer.plates(4D, 8D)).isEqualTo(5);
    assertThat(StealthArmorLayer.plates(8D, 8D)).isEqualTo(10);
    assertThat(StealthArmorLayer.plates(30D, 30D)).isEqualTo(10);
  }

  @Test
  void noMaximumMeansNoPlates() {
    assertThat(StealthArmorLayer.plates(3D, 0D)).isZero();
    assertThat(StealthArmorLayer.plates(3D, Double.NaN)).isZero();
  }
}

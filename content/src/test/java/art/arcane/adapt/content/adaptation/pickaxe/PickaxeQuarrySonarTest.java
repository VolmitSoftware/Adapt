package art.arcane.adapt.content.adaptation.pickaxe;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PickaxeQuarrySonarTest {
  @Test
  void oresLightAsTheSonarRingPasses() {
    assertThat(PickaxeQuarrySense.sonarDelay(0D, 16D)).isZero();
    assertThat(PickaxeQuarrySense.sonarDelay(8D, 16D)).isEqualTo(10);
    assertThat(PickaxeQuarrySense.sonarDelay(16D, 16D)).isEqualTo(20);
    assertThat(PickaxeQuarrySense.sonarDelay(40D, 16D)).isEqualTo(20);
    assertThat(PickaxeQuarrySense.sonarDelay(5D, 0D)).isZero();
  }
}

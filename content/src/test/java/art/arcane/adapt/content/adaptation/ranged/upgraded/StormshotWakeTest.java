package art.arcane.adapt.content.adaptation.ranged.upgraded;

import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Stormshot's plain wake length and the thud that steps up for each body the arrow passes. */
class StormshotWakeTest {
  @Test
  void thePlainWakeStopsTwoBlocksShortOfTheShootersEye() {
    Vec3 eye = new Vec3(0D, 65.6D, 0D);
    assertThat(Stormshot.wakeLength(new Vec3(0D, 65.6D, 3D), eye)).isCloseTo(1D, within(1.0E-9D));
    assertThat(Stormshot.wakeLength(new Vec3(0D, 65.6D, 30D), eye)).isCloseTo(2D, within(1.0E-9D));
    assertThat(Stormshot.wakeLength(new Vec3(0D, 65.6D, 2.1D), eye)).isLessThan(0.3D);
  }

  @Test
  void eachBodyPassedRaisesTheThudUpToACap() {
    assertThat(Stormshot.hitPitch(1)).isCloseTo(1.1F, within(1.0E-5F));
    assertThat(Stormshot.hitPitch(4)).isCloseTo(1.4F, within(1.0E-5F));
    assertThat(Stormshot.hitPitch(12)).isEqualTo(1.6F);
  }
}

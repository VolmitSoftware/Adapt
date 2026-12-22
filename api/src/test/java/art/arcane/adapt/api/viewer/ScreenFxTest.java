package art.arcane.adapt.api.viewer;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ScreenFxTest {
  private static final Id RUSH = Id.adapt("screen/rush");

  @Test
  void aPulseFadesInOverThreeTicks() {
    ScreenFx pulse = ScreenFx.pulse(RUSH, 0.25F, 6);

    assertThat(pulse.fadeInTicks()).isEqualTo(ScreenFx.MIN_FADE_IN_TICKS).isEqualTo(3);
    assertThat(pulse.holdTicks()).isZero();
    assertThat(pulse.fadeOutTicks()).isEqualTo(6);
  }

  @Test
  void noScreenEffectSnapsOn() {
    assertThat(new ScreenFx(RUSH, 0.25F, 0, 1, 5, null).fadeInTicks()).isEqualTo(3);
    assertThat(new ScreenFx(RUSH, 0.25F, 1, 1, 5, null).fadeInTicks()).isEqualTo(3);
    assertThat(new ScreenFx(RUSH, 0.25F, -4, -1, 5, null).fadeInTicks()).isEqualTo(3);
    assertThat(new ScreenFx(RUSH, 0.25F, 8, 1, 5, null).fadeInTicks()).isEqualTo(8);
  }

  @Test
  void aTintKeepsTheFadeIn() {
    ScreenFx tinted = ScreenFx.pulse(RUSH, 0.25F, 6).color(Rgb.of(0xB01818));

    assertThat(tinted.fadeInTicks()).isEqualTo(3);
    assertThat(tinted.color()).isEqualTo(Rgb.of(0xB01818));
  }

  @Test
  void pulsesOfOneEffectAreSpacedHalfASecondApart() {
    assertThat(ScreenFx.PULSE_SPACING_TICKS).isEqualTo(10);
  }
}

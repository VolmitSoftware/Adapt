package art.arcane.adapt.platform.entity;

import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EffectInstanceTest {
  private static final Id SPEED = Id.minecraft("speed");

  @Test
  void anEffectHidesItsSwirlAndShowsItsIconByDefault() {
    EffectInstance effect = EffectInstance.of(SPEED, 200, 1);

    assertThat(effect.particles()).isFalse();
    assertThat(effect.icon()).isTrue();
    assertThat(effect.ambient()).isFalse();
  }

  @Test
  void theSwirlShowsOnlyWhenAskedFor() {
    EffectInstance shown = EffectInstance.of(SPEED, 200, 1).withParticles(true);

    assertThat(shown.particles()).isTrue();
    assertThat(shown.icon()).isTrue();
    assertThat(shown).isNotEqualTo(EffectInstance.of(SPEED, 200, 1));
  }
}

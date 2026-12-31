package art.arcane.adapt.engine.component;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EffectToggleTest {
  private static class Base {
    private boolean showParticles = true;
  }

  private static class Custom extends Base {
    private Boolean showSounds;
  }

  private static class Legacy extends Base {
    private String showParticles = "off";
    private boolean showParticleEffects;
  }

  @Test
  void inheritedAndBoxedSettingsStayLiveAcrossChangesAndReplacement() {
    Custom first = new Custom();
    assertThat(EffectToggle.PARTICLES.read(first)).isTrue();
    assertThat(EffectToggle.SOUNDS.read(first)).isNull();
    ((Base) first).showParticles = false;
    first.showSounds = true;
    assertThat(EffectToggle.PARTICLES.read(first)).isFalse();
    assertThat(EffectToggle.SOUNDS.read(first)).isTrue();
    assertThat(EffectToggle.PARTICLES.read(new Custom())).isTrue();
    assertThat(EffectToggle.SOUNDS.read(new Custom())).isNull();
  }

  @Test
  void missingOrShadowedToggleLeavesTheDecisionToTheCaller() {
    assertThat(EffectToggle.PARTICLE_EFFECTS.read(new Custom())).isNull();
    Legacy legacy = new Legacy();
    assertThat(EffectToggle.PARTICLE_EFFECTS.read(legacy)).isFalse();
    assertThat(EffectToggle.PARTICLES.read(legacy)).isNull();
    assertThat(EffectToggle.SOUNDS.read(legacy)).isNull();
  }
}

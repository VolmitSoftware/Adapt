package art.arcane.adapt.engine.fx;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.platform.value.Rgb;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Effects take the skill's own colour, not the chat colour nearest to it. */
class FxSkillColorTest {
  @Test
  void aSkillsEffectsKeepItsExactColour() {
    assertThat(Fx.color(skill(SkillMaterial.CHRONOS_BRASS))).isEqualTo(SkillMaterial.CHRONOS_BRASS);
    assertThat(Fx.color(skill(SkillMaterial.NETHER_EMBER))).isEqualTo(SkillMaterial.NETHER_EMBER);
  }

  @Test
  void skillsThatShareANearestChatColourStillDiffer() {
    assertThat(Fx.color(skill(SkillMaterial.BLOCKING_SLATE))).isNotEqualTo(Fx.color(skill(SkillMaterial.STEALTH_SMOKE)));
  }

  private static Skill<?> skill(Rgb color) {
    Skill<?> skill = mock(Skill.class);
    when(skill.getColor()).thenReturn(color);
    return skill;
  }
}

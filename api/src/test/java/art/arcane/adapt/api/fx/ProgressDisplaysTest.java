package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The rune ring's glass follows the skill colour, never turns, and thins to nothing as the effect ends. */
class ProgressDisplaysTest {
  private static final ProgressDisplays.Look LOOK = new ProgressDisplays.Look(1.1D, 0.55D, 0.5D, 2.1D);

  @Test
  void theSkillColourPicksTheClosestStainedGlass() {
    assertThat(ProgressDisplays.glass(new Rgb(0x55, 0xFF, 0x55))).isEqualTo(Id.minecraft("lime_stained_glass"));
    assertThat(ProgressDisplays.glass(new Rgb(0xFF, 0x55, 0x55))).isEqualTo(Id.minecraft("red_stained_glass"));
    assertThat(ProgressDisplays.glass(null)).isEqualTo(Id.minecraft("white_stained_glass"));
  }

  @Test
  void partsKeepTheirTurnAsTheEffectPlays() {
    for (int index = 0; index < 12; index++) {
      Quat start = ProgressDisplays.rune(LOOK, index, 0D).leftRotation();
      assertThat(ProgressDisplays.rune(LOOK, index, 0.5D).leftRotation()).isEqualTo(start);
      assertThat(ProgressDisplays.rune(LOOK, index, 1D).leftRotation()).isEqualTo(start);
    }
  }

  @Test
  void theRingWidensAndTheBandRisesThenBothThinAway() {
    Transform ringOpen = ProgressDisplays.rune(LOOK, 0, 0.5D);
    Transform ringEnd = ProgressDisplays.rune(LOOK, 0, 1D);
    Transform bandStart = ProgressDisplays.sliver(LOOK, 0, 0.1D);
    Transform bandEnd = ProgressDisplays.sliver(LOOK, 0, 1D);

    assertThat(ringEnd.scale().x()).isLessThan(ringOpen.scale().x() / 10D);
    assertThat(bandEnd.translation().y()).isGreaterThan(bandStart.translation().y() + 1.5D);
    assertThat(bandEnd.scale().y()).isLessThan(0.05D);
  }
}

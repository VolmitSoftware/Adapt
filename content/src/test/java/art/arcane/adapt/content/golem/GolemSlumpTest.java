package art.arcane.adapt.content.golem;

import art.arcane.adapt.api.fx.Ease;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class GolemSlumpTest {
  @Test
  void theHeadBowsAllTheWayInItsStepsAndNeverPastTheBow() {
    float last = 0F;
    for (int step = 1; step <= GolemSlump.STEPS; step++) {
      float pitch = GolemSlump.pitch(0F, GolemSlump.BOWED, step, Ease.IN_OUT_SINE);
      assertThat(pitch).isGreaterThan(last).isLessThanOrEqualTo(GolemSlump.BOWED);
      last = pitch;
    }
    assertThat(last).isEqualTo(GolemSlump.BOWED, within(1.0E-4F));
  }

  @Test
  void theHeadComesUpLevelAndRisesFastestFirst() {
    float first = GolemSlump.pitch(GolemSlump.BOWED, 0F, 1, Ease.OUT_QUAD);
    float second = GolemSlump.pitch(GolemSlump.BOWED, 0F, 2, Ease.OUT_QUAD);
    assertThat(GolemSlump.BOWED - first).isGreaterThan(first - second);
    assertThat(GolemSlump.pitch(GolemSlump.BOWED, 0F, GolemSlump.STEPS, Ease.OUT_QUAD)).isEqualTo(0F, within(1.0E-4F));
  }
}

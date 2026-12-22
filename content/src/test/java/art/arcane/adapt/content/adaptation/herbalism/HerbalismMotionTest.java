package art.arcane.adapt.content.adaptation.herbalism;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class HerbalismMotionTest {
  @Test
  void sweepOrderRunsOutwardFromTheCentre() {
    List<int[]> ordered = HerbalismMotion.sweepOrder(List.of(new int[]{2, 0}, new int[]{0, 0}, new int[]{1, 1},
        new int[]{0, 1}));
    assertThat(ordered.get(0)).containsExactly(0, 0);
    assertThat(ordered.get(1)).containsExactly(0, 1);
    assertThat(ordered.get(2)).containsExactly(1, 1);
    assertThat(ordered.get(3)).containsExactly(2, 0);
  }
}

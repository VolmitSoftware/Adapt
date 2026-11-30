package art.arcane.adapt.content.golem.gui;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The golem window's guide button never sits on or against a rune slot. */
class GolemGuideCellTest {
  @Test
  void theGuideTakesTheRuneRowsRightEndWhileTheRunesStayAClearCellAway() {
    for (int slots = 0; slots <= GolemLayout.WIDTH; slots++) {
      int cell = GolemGui.guideCell(slots);
      if (cell == GolemGui.RIGHT_EDGE) {
        for (int index = 0; index < slots; index++) {
          assertThat(GolemLayout.centeredPosition(index, slots)).as("slots %d", slots).isLessThan(GolemGui.RIGHT_EDGE - 1);
        }
      } else {
        assertThat(cell).isEqualTo(GolemGui.GUIDE_FALLBACK);
        assertThat(GolemLayout.centeredPosition(slots - 1, slots)).as("slots %d", slots).isGreaterThanOrEqualTo(GolemGui.RIGHT_EDGE - 1);
      }
    }
    assertThat(GolemGui.guideCell(0)).isEqualTo(GolemGui.RIGHT_EDGE);
    assertThat(GolemGui.guideCell(3)).isEqualTo(GolemGui.RIGHT_EDGE);
    assertThat(GolemGui.guideCell(GolemLayout.WIDTH)).isEqualTo(GolemGui.GUIDE_FALLBACK);
  }
}

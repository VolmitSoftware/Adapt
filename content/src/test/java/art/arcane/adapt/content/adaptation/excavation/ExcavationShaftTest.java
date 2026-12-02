package art.arcane.adapt.content.adaptation.excavation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ExcavationShaftTest {
  private static final int MIN_HEIGHT = -64;

  @Test
  void burrowDigsTheSuperflatSurfaceWithTheDefaultMargin() {
    int margin = new ExcavationBurrow.Config().safeFloorMargin;
    assertFalse(ExcavationShaft.atFloor(-61, MIN_HEIGHT, margin));
    assertFalse(ExcavationShaft.atFloor(-50, MIN_HEIGHT, margin));
  }

  @Test
  void shaftStopsAtTheMargin() {
    assertTrue(ExcavationShaft.atFloor(-63, MIN_HEIGHT, 1));
    assertTrue(ExcavationShaft.atFloor(-48, MIN_HEIGHT, 16));
    assertFalse(ExcavationShaft.atFloor(-47, MIN_HEIGHT, 16));
    assertTrue(ExcavationShaft.atFloor(-64, MIN_HEIGHT, -5));
  }
}

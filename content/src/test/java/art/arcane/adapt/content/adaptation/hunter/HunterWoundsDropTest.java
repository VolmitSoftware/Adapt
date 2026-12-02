package art.arcane.adapt.content.adaptation.hunter;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HunterWoundsDropTest {
  @Test
  void scatterIsStableAndInRange() {
    UUID id = UUID.fromString("8e3c3f3a-6a8b-4b5e-9d0a-0f6b2a7c1d11");
    for (int slot = 0; slot < 200; slot++) {
      for (int channel = 0; channel < 3; channel++) {
        double value = HunterWounds.scatter(id, slot, channel);
        assertTrue(value >= 0.0D && value < 1.0D);
        assertEquals(value, HunterWounds.scatter(id, slot, channel));
      }
    }
    assertNotEquals(HunterWounds.scatter(id, 1, 0), HunterWounds.scatter(id, 2, 0));
  }

  @Test
  void dropsLingerNineSegmentLengthsByDefault() {
    assertEquals(270, new HunterWounds.Style(0.06D, 30).lingerTicks());
  }
}

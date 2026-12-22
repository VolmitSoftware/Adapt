package art.arcane.adapt.api.projectile;

import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** A bolt can be drawn as an item of its own in place of its style's arrow. */
class BoltSpecShowsTest {
  private static final Id BOLT = Id.adapt("bolt");

  @Test
  void aBoltShowsTheItemItWasGiven() {
    assertEquals(Id.minecraft("ender_eye"), BoltSpec.builder(BOLT).shows(Id.minecraft("ender_eye")).build().shows());
  }

  @Test
  void aBoltShowsNothingOfItsOwnByDefault() {
    assertNull(BoltSpec.builder(BOLT).build().shows());
  }
}

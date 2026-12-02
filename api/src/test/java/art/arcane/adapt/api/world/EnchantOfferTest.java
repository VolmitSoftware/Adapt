package art.arcane.adapt.api.world;

import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EnchantOfferTest {
  @Test
  void theFirstClueIsTheVanillaHint() {
    EnchantOffer offer = new EnchantOffer(1, 12, List.of(new EnchantOffer.Clue(Id.minecraft("sharpness"), 3),
        new EnchantOffer.Clue(Id.minecraft("looting"), 2)));
    assertEquals(Id.minecraft("sharpness"), offer.clue());
    assertEquals(3, offer.clueLevel());
  }

  @Test
  void anOfferWithoutAClueHintsNothing() {
    EnchantOffer offer = new EnchantOffer(0, 5, null, 0);
    assertNull(offer.clue());
    assertEquals(0, offer.clues().size());
  }

  @Test
  void slotsOutsideTheTableAreRefused() {
    assertThrows(IllegalArgumentException.class, () -> new EnchantOffer(3, 1, null, 0));
  }
}

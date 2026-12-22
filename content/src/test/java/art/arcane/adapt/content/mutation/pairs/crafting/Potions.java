package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;

import java.util.List;

/** Potions for the brewing tests, carrying one custom effect. */
final class Potions {
  private Potions() {
  }

  static ItemRef of(String effect, int ticks) {
    return of(Id.minecraft(effect), ticks, 0, "potion");
  }

  static ItemRef of(String effect, int ticks, int amplifier) {
    return of(Id.minecraft(effect), ticks, amplifier, "potion");
  }

  static ItemRef of(Id effect, int ticks, int amplifier, String holder) {
    ItemRef potion = FakeItem.of(holder);
    potion.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(EffectInstance.of(effect, ticks, amplifier))));
    return potion;
  }
}

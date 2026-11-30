package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The effects a potion item gives: its base potion's and its custom ones. */
final class Potions {
  private Potions() {
  }

  static List<EffectInstance> effects(@Nullable ItemRef item) {
    List<EffectInstance> effects = new ArrayList<>();
    PotionContents contents = item == null || item.isEmpty() ? null : item.potionContents().orElse(null);
    if (contents == null) {
      return effects;
    }
    if (contents.potion() != null) {
      effects.addAll(AdaptApi.platform().host().registries().potionEffects(contents.potion()));
    }
    effects.addAll(contents.customEffects());
    return effects;
  }
}

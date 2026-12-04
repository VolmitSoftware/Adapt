package art.arcane.adapt.api.item;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentIds;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * A brewing stand recipe an adaptation adds. Only a stand whose owner has learned the adaptation brews it.
 *
 * @param id           the recipe's own id
 * @param ingredient   the item in the top slot
 * @param basePotion   what the bottles must be
 * @param result       what each bottle becomes
 * @param brewingTicks how long it brews; vanilla is 400
 * @param fuelCost     blaze fuel used; vanilla is 1 of 20 per powder
 */
@ApiStatus.AvailableSince("1.0.0")
public record BrewingRecipe(Id id, Id ingredient, ItemRef basePotion, ItemRef result, int brewingTicks, int fuelCost) {
  public BrewingRecipe {
    ContentIds.require(id, "brewing recipe");
    Objects.requireNonNull(ingredient, "ingredient");
    Objects.requireNonNull(basePotion, "basePotion");
    Objects.requireNonNull(result, "result");
    if (brewingTicks < 1 || fuelCost < 0) {
      throw new IllegalArgumentException("Invalid brewing time or fuel cost for " + id);
    }
  }

  /**
   * Whether a stand bottle counts as the base: a stack similar to it once its {@link BrewMarks} are left out, or, for a
   * plain base potion, a bottle of the same kind and potion type whose extra effects are only that type's own, as a
   * lengthened or brewer-stamped brew of it.
   */
  public boolean takes(ItemRef bottle) {
    if (basePotion.isSimilar(bottle)) {
      return true;
    }
    if (bottle == null || bottle.isEmpty() || !bottle.type().equals(basePotion.type())) {
      return false;
    }
    if (basePotion.isSimilar(BrewMarks.unmarked(bottle))) {
      return true;
    }
    PotionContents base = basePotion.potionContents().orElse(null);
    PotionContents contents = bottle.potionContents().orElse(null);
    if (base == null || contents == null || base.potion() == null || !base.customEffects().isEmpty()
        || !base.potion().equals(contents.potion())) {
      return false;
    }
    Set<Id> own = new HashSet<>();
    for (EffectInstance effect : AdaptApi.platform().host().registries().potionEffects(base.potion())) {
      own.add(effect.type());
    }
    for (EffectInstance effect : contents.customEffects()) {
      if (!own.contains(effect.type())) {
        return false;
      }
    }
    return true;
  }
}

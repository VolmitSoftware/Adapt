package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BrewingStandRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Reading a finished custom brew: which recipe it was, who brewed it and which bottles it filled. */
final class StandBrews {
  private StandBrews() {
  }

  /** The recipe of {@code owner} that finished, or null when the brew was another adaptation's. */
  static @Nullable BrewingRecipe recipe(Adaptation<?> owner, AdaptBrewCompleteEvent e) {
    Id id = Id.tryParseAdapt(e.recipeId());
    if (id == null) {
      return null;
    }
    for (BrewingRecipe recipe : owner.getBrewingRecipes()) {
      if (recipe.id().equals(id)) {
        return recipe;
      }
    }
    return null;
  }

  /** The online brewer of a finished brew, or null. */
  static @Nullable PlayerRef brewer(AdaptBrewCompleteEvent e) {
    return e.brewerId() == null ? null : AdaptApi.platform().host().player(e.brewerId());
  }

  /** The bottle slots now holding {@code recipe}'s result. */
  static List<Integer> filled(BrewingStandRef stand, BrewingRecipe recipe) {
    List<Integer> slots = new ArrayList<>(BrewingStandRef.BOTTLE_SLOTS);
    for (int slot = 0; slot < BrewingStandRef.BOTTLE_SLOTS; slot++) {
      ItemRef bottle = stand.bottle(slot);
      if (!bottle.isEmpty() && recipe.result().isSimilar(bottle)) {
        slots.add(slot);
      }
    }
    return slots;
  }

  /** The stand of a finished brew. */
  static Optional<BrewingStandRef> stand(AdaptBrewCompleteEvent e) {
    return e.block().brewingStand();
  }
}

package art.arcane.adapt.api.item;

import art.arcane.adapt.api.content.ContentIds;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.List;
import java.util.Objects;

/**
 * A recipe made at a block of the world rather than a crafting table, as recipe views show it: {@code center} on the
 * {@code station} block and {@code surroundings} set around it in order make {@code result}, from {@code requiredLevel}
 * of the adaptation that lists it on. A Golemancy plinth infusion is one: a lodestone, the item on it and the items on
 * its four pedestals.
 *
 * @param key           the recipe's own id
 * @param station       the block the recipe is made at
 * @param center        the item on the station
 * @param surroundings  the items set around it, in the order views place them
 * @param result        what the recipe makes
 * @param requiredLevel the adaptation level that unlocks it
 */
@ApiStatus.Experimental
public record StationRecipe(Id key, Id station, Ingredient center, List<Ingredient> surroundings, ItemRef result, int requiredLevel) {
  /** The most items around the centre: a recipe view holds nine, the station, the centre and these. */
  public static final int MOST_SURROUNDINGS = 7;

  public StationRecipe {
    ContentIds.require(key, "station recipe");
    Objects.requireNonNull(station, "station");
    Objects.requireNonNull(center, "center");
    surroundings = List.copyOf(surroundings);
    if (surroundings.size() > MOST_SURROUNDINGS) {
      throw new IllegalArgumentException("A station recipe sets at most " + MOST_SURROUNDINGS + " items around its centre: " + key);
    }
    Objects.requireNonNull(result, "result");
    if (requiredLevel < 1) {
      throw new IllegalArgumentException("A station recipe needs a level of at least 1: " + key);
    }
  }
}

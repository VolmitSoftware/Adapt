package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.RayHit;
import org.jetbrains.annotations.Nullable;

import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.List;

/** Deconstruction's take apart, reused by the abilities that change how much it gives back. */
final class Salvage {
  static final Id SHEARS = Id.minecraft("shears");
  private static final double REACH = 6D;

  private Salvage() {
  }

  static @Nullable CraftingDeconstruction deconstruction() {
    CraftingDeconstruction deconstruction = PairAbility.owned(CraftingDeconstruction.ID, CraftingDeconstruction.class);
    return deconstruction == null || !deconstruction.isEnabled() ? null : deconstruction;
  }

  /** The dropped stack the player looks at within Deconstruction's reach, or null. */
  static @Nullable ItemEntityRef lookedAt(PlayerRef player) {
    Loc eye = player.eyeLocation();
    RayHit hit = player.world().rayTraceEntityHit(eye.position(), eye.direction(), REACH, 0D,
        (EntityRef entity) -> entity instanceof ItemEntityRef);
    return hit != null && hit.entity() instanceof ItemEntityRef item && item.isValid() ? item : null;
  }

  /**
   * The materials {@code source} breaks into, as Deconstruction picks them: the main ingredient of its recipe, scaled
   * so {@code share} 1 gives back all of it (Deconstruction itself gives half). Where an item has several recipes the
   * one returning the least is used, so a take apart never pays more than the cheapest way to craft it. A recipe that
   * takes the item itself, such as a repair or a crate packed around it, is no way to make it and is skipped, as is
   * any of Adapt's own ability recipes. Empty when it does not break down.
   */
  static List<ItemRef> materials(ItemRef source, double share) {
    if (deconstruction() == null || source == null || source.isEmpty() || GolemItems.isGolemItem(source)
        || (Armor.is(source) && source.damage() > 0)) {
      return List.of();
    }
    Id best = null;
    int bestFull = Integer.MAX_VALUE;
    ItemRef plain = lookup(source);
    for (RecipeView recipe : AdaptApi.platform().recipes().recipesFor(plain)) {
      Map<Id, Integer> counts = ingredients(recipe);
      if (!CraftingDeconstruction.reversible(recipe) || counts.containsKey(source.type()) || takes(recipe, plain)) {
        continue;
      }
      Map.Entry<Id, Integer> main = null;
      for (Map.Entry<Id, Integer> ingredient : counts.entrySet()) {
        if (main == null || ingredient.getValue() > main.getValue()) {
          main = ingredient;
        }
      }
      int full = main == null ? 0 : (main.getValue() * source.amount()) / Math.max(1, recipe.result().amount());
      if (full > 0 && full < bestFull) {
        best = main.getKey();
        bestFull = full;
      }
    }
    int amount = best == null ? 0 : (int) Math.floor(bestFull * Math.max(0D, Math.min(1D, share)));
    return amount <= 0 ? List.of() : stacks(best, amount);
  }

  private static ItemRef lookup(ItemRef source) {
    return Armor.is(source) ? AdaptApi.platform().host().items().create(source.type(), source.amount()) : source;
  }

  /** Whether any slot of {@code recipe} accepts {@code item}, such as a repair slot that takes any armor piece. */
  private static boolean takes(RecipeView recipe, ItemRef item) {
    Collection<RecipeChoice> choices = recipe.kind() == RecipeView.Kind.SHAPED ? recipe.shapedChoices().values()
        : recipe.choices();
    for (RecipeChoice choice : choices) {
      if (choice != null && choice.test(item)) {
        return true;
      }
    }
    return false;
  }

  /** Each ingredient type of a crafting recipe with how many cells it fills. */
  private static Map<Id, Integer> ingredients(RecipeView recipe) {
    Map<Id, Integer> counts = new HashMap<>();
    if (recipe.kind() == RecipeView.Kind.SHAPED) {
      for (String row : recipe.shape()) {
        for (char cell : row.toCharArray()) {
          RecipeChoice choice = recipe.shapedChoices().get(cell);
          if (choice != null && choice.representativeType() != null) {
            counts.merge(choice.representativeType(), 1, Integer::sum);
          }
        }
      }
    } else {
      for (RecipeChoice choice : recipe.choices()) {
        if (choice.representativeType() != null) {
          counts.merge(choice.representativeType(), 1, Integer::sum);
        }
      }
    }
    return counts;
  }

  /** {@code amount} of {@code type} split into full stacks. */
  static List<ItemRef> stacks(Id type, int amount) {
    int max = Math.max(1, AdaptApi.platform().host().items().maxStackSize(type));
    List<ItemRef> stacks = new ArrayList<>();
    int left = amount;
    while (left > 0) {
      int size = Math.min(max, left);
      stacks.add(AdaptApi.platform().host().items().create(type, size));
      left -= size;
    }
    return stacks;
  }

  /** Replaces the dropped stack with {@code materials}, the first in place and the rest dropped beside it. */
  static void replace(ItemEntityRef entity, List<ItemRef> materials) {
    if (materials.isEmpty()) {
      return;
    }
    Loc at = entity.location();
    entity.setItem(materials.getFirst());
    for (int index = 1; index < materials.size(); index++) {
      at.world().dropItem(at.position(), materials.get(index));
    }
  }

  /** Wears the held tool by {@code uses}, breaking it when it runs out. */
  static void wear(PlayerRef player, ItemRef held, int uses) {
    int max = held.maxDamage() > 0 ? held.maxDamage() : AdaptApi.platform().host().items().maxDurability(held.type());
    if (max <= 0) {
      return;
    }
    int damage = held.damage() + Math.max(0, uses);
    if (damage >= max) {
      player.inventory().setMainHand(AdaptApi.platform().host().items().empty());
    } else {
      ItemRef worn = held.copy();
      worn.setDamage(damage);
      player.inventory().setMainHand(worn);
    }
  }
}

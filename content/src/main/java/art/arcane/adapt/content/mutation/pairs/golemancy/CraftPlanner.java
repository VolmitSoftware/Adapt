package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Plans one craft of a target item from a chest's contents, crafting the intermediates it lacks up to a depth, on a
 * copy of the chest. Only exact server crafting recipes are used and nothing is created beyond what they make;
 * ingredients with a crafting remainder (buckets, bottles) give it back.
 */
final class CraftPlanner {
  /** Vanilla crafting remainders: RecipeView carries none, and these are every vanilla item that has one. */
  static final Map<Id, Id> REMAINDERS = Map.of(Id.minecraft("milk_bucket"), Id.minecraft("bucket"),
      Id.minecraft("water_bucket"), Id.minecraft("bucket"), Id.minecraft("lava_bucket"), Id.minecraft("bucket"),
      Id.minecraft("honey_bottle"), Id.minecraft("glass_bottle"), Id.minecraft("dragon_breath"), Id.minecraft("glass_bottle"));

  private final int budget;
  private int spent;

  private CraftPlanner(int budget) {
    this.budget = budget;
  }

  /** The chest after one craft of {@code target}, or null when the ingredients cannot be found within {@code depth}. */
  static @Nullable Plan plan(InventoryRef chest, Id target, int depth, int budget) {
    Plan start = Plan.of(chest);
    CraftPlanner planner = new CraftPlanner(budget);
    Set<Id> path = new HashSet<>(Set.of(target));
    for (RecipeView recipe : recipes(target)) {
      Plan done = planner.craft(recipe, start.copy(), depth, path);
      if (done != null) {
        return done;
      }
    }
    return null;
  }

  private static List<RecipeView> recipes(Id type) {
    List<RecipeView> usable = new ArrayList<>();
    for (RecipeView recipe : AdaptApi.platform().recipes().recipesFor(AdaptApi.platform().host().items().create(type, 1))) {
      if ((recipe.kind() == RecipeView.Kind.SHAPED || recipe.kind() == RecipeView.Kind.SHAPELESS) && CraftingDeconstruction.reversible(recipe)
          && !recipe.result().isEmpty()) {
        usable.add(recipe);
      }
    }
    return usable;
  }

  private @Nullable Plan craft(RecipeView recipe, Plan plan, int depth, Set<Id> path) {
    if (++spent > budget) {
      return null;
    }
    Plan current = plan;
    for (RecipeChoice input : inputs(recipe)) {
      Id taken = current.take(input);
      if (taken == null) {
        Plan made = depth <= 0 ? null : make(input, current, depth - 1, path);
        taken = made == null ? null : made.take(input);
        if (taken == null) {
          return null;
        }
        current = made;
      }
      Id remainder = REMAINDERS.get(taken);
      if (remainder != null) {
        current.made.add(AdaptApi.platform().host().items().create(remainder, 1));
      }
    }
    current.made.add(recipe.result().copy());
    current.crafts++;
    return current;
  }

  /** {@code plan} after crafting something {@code input} accepts, or null. */
  private @Nullable Plan make(RecipeChoice input, Plan plan, int depth, Set<Id> path) {
    List<Id> types = input.isExact() ? List.of(input.representativeType()) : input.types();
    for (Id type : types) {
      if (type == null || path.contains(type)) {
        continue;
      }
      path.add(type);
      try {
        for (RecipeView recipe : recipes(type)) {
          Plan done = craft(recipe, plan.copy(), depth, path);
          if (done != null) {
            return done;
          }
        }
      } finally {
        path.remove(type);
      }
    }
    return null;
  }

  private static List<RecipeChoice> inputs(RecipeView recipe) {
    if (recipe.kind() == RecipeView.Kind.SHAPELESS) {
      return recipe.choices();
    }
    List<RecipeChoice> inputs = new ArrayList<>();
    for (String row : recipe.shape()) {
      for (char cell : row.toCharArray()) {
        RecipeChoice choice = recipe.shapedChoices().get(cell);
        if (choice != null) {
          inputs.add(choice);
        }
      }
    }
    return inputs;
  }

  /** A chest copy: its slots after taking ingredients and what the crafts made, final result last. */
  static final class Plan {
    final List<ItemRef> slots;
    final List<ItemRef> made;
    int crafts;

    private Plan(List<ItemRef> slots, List<ItemRef> made, int crafts) {
      this.slots = slots;
      this.made = made;
      this.crafts = crafts;
    }

    static Plan of(InventoryRef chest) {
      List<ItemRef> slots = new ArrayList<>(chest.size());
      for (int slot = 0; slot < chest.size(); slot++) {
        ItemRef item = chest.item(slot);
        slots.add(item == null || item.isEmpty() ? null : item.copy());
      }
      return new Plan(slots, new ArrayList<>(), 0);
    }

    Plan copy() {
      List<ItemRef> slotCopies = new ArrayList<>(slots.size());
      for (ItemRef item : slots) {
        slotCopies.add(item == null ? null : item.copy());
      }
      List<ItemRef> madeCopies = new ArrayList<>(made.size());
      for (ItemRef item : made) {
        madeCopies.add(item.copy());
      }
      return new Plan(slotCopies, madeCopies, crafts);
    }

    /** Takes one item {@code input} accepts, what the crafts made first; its type, or null when none is left. */
    @Nullable Id take(RecipeChoice input) {
      for (ItemRef item : made) {
        if (item.amount() > 0 && input.test(item)) {
          item.setAmount(item.amount() - 1);
          made.removeIf((ItemRef stack) -> stack.amount() <= 0);
          return item.type();
        }
      }
      for (int slot = 0; slot < slots.size(); slot++) {
        ItemRef item = slots.get(slot);
        if (item != null && item.amount() > 0 && input.test(item)) {
          Id type = item.type();
          slots.set(slot, item.amount() <= 1 ? null : item.copyWithAmount(item.amount() - 1));
          return type;
        }
      }
      return null;
    }

    /** The result of the last craft. */
    ItemRef result() {
      return made.get(made.size() - 1);
    }
  }
}

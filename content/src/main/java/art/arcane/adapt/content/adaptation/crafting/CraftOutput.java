package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.crafting.Forging;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pair recipes whose yield grows with the crafter's level. Only a crafter whose ability is at the recipe's minimum
 * level or above sees and takes the result; it carries their crafter mark, and the count is set on every result the
 * grid shows, so each result of a shift-click batch and Bulk Artisan's extra batch get it too.
 * {@link #register} must be wired once.
 */
public final class CraftOutput {
  private static final Id STAMP_SOURCE = Id.adapt("craft_output");
  private static final Map<Id, Rule> RULES = new ConcurrentHashMap<>();

  private CraftOutput() {
  }

  /**
   * Makes recipe {@code recipe} yield {@code outputByLevel[level - 1]} items for a crafter whose {@code owner} level is
   * at least {@code minLevel}; anyone below sees no result. A later call for the same recipe replaces it.
   */
  public static void byLevel(PairAbility<?> owner, Id recipe, int[] outputByLevel, int minLevel) {
    if (outputByLevel.length == 0) {
      throw new IllegalArgumentException("A per-level output list is empty");
    }
    RULES.put(recipe, new Rule(owner, outputByLevel.clone(), Math.max(1, minLevel)));
  }

  public static void register(ContentRegistrar registrar) {
    registrar.listener(new Listener());
    CraftingStations.contributeResult(STAMP_SOURCE, CraftOutput::stampExtra);
  }

  /** The result a player may take from {@code recipe}: sized and marked, empty when they lack the level, null when no rule. */
  static @Nullable ItemRef result(PlayerRef player, @Nullable Id recipe, ItemRef shown) {
    Rule rule = recipe == null ? null : RULES.get(recipe);
    if (rule == null || shown == null || shown.isEmpty()) {
      return null;
    }
    int level = rule.owner().getActiveLevel(player);
    if (level < rule.minLevel()) {
      return AdaptApi.platform().host().items().empty();
    }
    ItemRef sized = shown.copy();
    sized.setAmount(Math.max(1, Math.min(sized.maxStackSize(), PairAbility.byLevel(rule.outputs(), level))));
    Forging.stamp(sized, player);
    return sized;
  }

  /** Marks Bulk Artisan's extra stack of a level-yield result, which posts no craft event. */
  private static ItemRef stampExtra(PlayerRef player, ItemRef made) {
    if (Forging.crafter(made) != null) {
      return made;
    }
    for (Map.Entry<Id, Rule> entry : RULES.entrySet()) {
      RecipeView recipe = AdaptApi.platform().recipes().recipe(entry.getKey()).orElse(null);
      if (recipe != null && recipe.result().type().equals(made.type())
          && entry.getValue().owner().getActiveLevel(player) >= entry.getValue().minLevel()) {
        ItemRef stamped = made.copy();
        Forging.stamp(stamped, player);
        return stamped;
      }
    }
    return made;
  }

  private record Rule(PairAbility<?> owner, int[] outputs, int minLevel) {
  }

  /** Sizes each result the grid shows and refuses the take below the minimum level. */
  public static final class Listener {
    @Handle(priority = EventPriority.HIGH)
    public void on(PrepareItemCraftEvent e) {
      ItemRef result = result(e.player(), e.recipeKey(), e.result());
      if (result != null) {
        e.setResult(result);
      }
    }

    @Handle(priority = EventPriority.HIGH)
    public void on(CraftItemEvent e) {
      if (e.action() == InventoryAction.NOTHING || e.action() == InventoryAction.CLONE_STACK) {
        return;
      }
      ItemRef result = result(e.player(), e.recipeKey(), e.currentItem());
      if (result == null) {
        return;
      }
      if (result.isEmpty()) {
        e.setCancelled(true);
      } else {
        e.setCurrentItem(result);
      }
    }
  }
}

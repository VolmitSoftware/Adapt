package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Small crafting grid steps the refund and bonus abilities share. */
final class Refunds {
  private Refunds() {
  }

  /** Puts {@code item} in the inventory and drops what does not fit at the player's feet. */
  static void give(PlayerRef player, ItemRef item) {
    if (item == null || item.isEmpty()) {
      return;
    }
    FidelityKit.fly(item, bench(player), player);
    for (ItemRef spill : player.inventory().addItem(item)) {
      if (spill != null && !spill.isEmpty()) {
        player.world().dropItemNaturally(player.location().position(), spill);
      }
    }
  }

  /** Reserves a price from storage, retaining the item data needed to undo a refused craft. */
  static @Nullable List<ItemRef> take(PlayerRef player, List<Id> types, int amount) {
    if (amount <= 0) {
      return List.of();
    }
    List<ItemRef> stacks = player.inventory().contents();
    List<ItemRef> taken = new ArrayList<>();
    for (Id type : types) {
      for (ItemRef stack : stacks) {
        if (stack == null || stack.isEmpty() || !type.equals(stack.type())) {
          continue;
        }
        int removed = player.inventory().removeSimilar(stack, Math.min(amount, stack.amount()));
        if (removed > 0) {
          taken.add(stack.copyWithAmount(removed));
          amount -= removed;
          if (amount == 0) {
            return taken;
          }
        }
      }
    }
    taken.forEach(item -> give(player, item));
    return null;
  }

  /** Where the player's crafting grid is drawn from: just in front of their eyes. */
  static Loc bench(PlayerRef player) {
    return player.eyeLocation().add(player.location().direction().multiply(0.8D));
  }

  /** {@code amount} of {@code type}, given as full stacks. */
  static void give(PlayerRef player, Id type, int amount) {
    for (ItemRef stack : Salvage.stacks(type, amount)) {
      give(player, stack);
    }
  }

  /** Whether the click takes the result out of the grid: an empty cursor, a drop, a shift-click or a number key. */
  static boolean takes(CraftItemEvent e) {
    if (e.isCancelled() || e.currentItem() == null || e.currentItem().isEmpty()) {
      return false;
    }
    return switch (e.action()) {
      case PICKUP_ALL, PICKUP_SOME, PICKUP_HALF, PICKUP_ONE -> e.cursor() == null || e.cursor().isEmpty();
      case DROP_ALL_SLOT, DROP_ONE_SLOT, MOVE_TO_OTHER_INVENTORY, HOTBAR_SWAP -> true;
      default -> false;
    };
  }

  /** Control-drop can repeat the recipe from stacked inputs just like a shift-click. */
  static boolean batch(CraftItemEvent e) {
    if (e.action() == InventoryAction.MOVE_TO_OTHER_INVENTORY) {
      return true;
    }
    if (e.action() != InventoryAction.DROP_ALL_SLOT || e.click() != ClickKind.CONTROL_DROP) {
      return false;
    }
    return e.matrix().stream().noneMatch(item -> !item.isEmpty() && item.amount() == 1);
  }

  /** Each ingredient type in the grid with its count. */
  static Map<Id, Integer> counts(List<ItemRef> matrix) {
    Map<Id, Integer> counts = new LinkedHashMap<>();
    for (ItemRef cell : matrix) {
      if (cell != null && !cell.isEmpty() && !cell.type().isAir()) {
        counts.merge(cell.type(), 1, Integer::sum);
      }
    }
    return counts;
  }

  /** Whether some recipe makes {@code material} back out of {@code result}, so a refund could loop. */
  static boolean reversible(Id result, Id material) {
    ItemRef probe = AdaptApi.platform().host().items().create(material, 1);
    for (RecipeView recipe : AdaptApi.platform().recipes().recipesFor(probe)) {
      List<RecipeChoice> choices = new ArrayList<>(recipe.choices());
      choices.addAll(recipe.shapedChoices().values());
      for (RecipeChoice choice : choices) {
        if (choice.types().contains(result)) {
          return true;
        }
      }
    }
    return false;
  }
}

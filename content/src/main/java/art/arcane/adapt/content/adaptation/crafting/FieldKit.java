package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Portable Tables, Backpacks and Compactor: a shift-craft whose result the full inventory cannot take
 * goes into the Backpack instead.
 */
public final class FieldKit {
  public static final Id ID = Id.adapt("crafting/field_kit");
  public static final List<Id> MEMBERS = List.of(CraftingStations.ID, CraftingBackpacks.ID, CraftingCompactor.ID);

  private FieldKit() {
  }

  /**
   * Crafts a table shift-click whose result has no room in the player's inventory into the Backpack they wear or carry
   * on the hotbar, as many times as the grid and the Backpack allow. True when it crafted, the click then cancelled.
   */
  public static boolean craft(Skill<?> skill, CraftItemEvent e) {
    PlayerRef player = e.player();
    ItemRef result = e.currentItem();
    InventoryRef grid = player.openMenuInventory();
    if (e.viewKind() != InventoryKind.WORKBENCH || e.action() != InventoryAction.MOVE_TO_OTHER_INVENTORY
        || result == null || result.isEmpty() || grid == null || e.recipeKey() == null || !skill.mastery(player, ID)
        || player.inventory().remainingAfterAdd(result) < result.amount()
        || !(AdaptApi.content().adaptation(CraftingBackpacks.ID).orElse(null) instanceof CraftingBackpacks packs)) {
      return false;
    }
    RecipeView recipe = AdaptApi.platform().recipes().recipe(e.recipeKey()).orElse(null);
    int crafts = recipe == null || !CraftingIngredients.fixedResult(recipe) ? 0 : crafts(e.matrix(), grid);
    if (crafts <= 0) {
      return false;
    }
    int stowed = packs.stow(player, result.copyWithAmount(crafts * result.amount()), result.amount());
    if (stowed <= 0) {
      return false;
    }
    take(e.matrix(), grid, stowed / result.amount());
    e.setCancelled(true);
    player.updateInventory();
    return true;
  }

  /** How often the grid can craft: its smallest stack; none when a cell keeps a container or no longer matches the click. */
  private static int crafts(List<ItemRef> matrix, InventoryRef grid) {
    int crafts = Integer.MAX_VALUE;
    for (int cell = 0; cell < matrix.size(); cell++) {
      ItemRef stack = matrix.get(cell);
      if (stack == null || stack.isEmpty()) {
        continue;
      }
      ItemRef held = grid.item(cell + 1);
      if (!held.isSimilar(stack) || held.amount() != stack.amount() || CraftingIngredients.remainder(stack.type(), 1) != null) {
        return 0;
      }
      crafts = Math.min(crafts, stack.amount());
    }
    return crafts == Integer.MAX_VALUE ? 0 : crafts;
  }

  private static void take(List<ItemRef> matrix, InventoryRef grid, int crafts) {
    for (int cell = 0; cell < matrix.size(); cell++) {
      ItemRef stack = matrix.get(cell);
      if (stack == null || stack.isEmpty()) {
        continue;
      }
      if (stack.amount() > crafts) {
        grid.setItem(cell + 1, stack.copyWithAmount(stack.amount() - crafts));
      } else {
        grid.clear(cell + 1);
      }
    }
  }
}

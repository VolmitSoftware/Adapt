package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.content.adaptation.crafting.CraftingStations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.testkit.Clicks;
import art.arcane.adapt.testkit.FakeItem;

/** Opening and closing a Portable Table in the tests that need one. */
final class PortableBench {
  private PortableBench() {
  }

  static void open(CraftingBench craft) {
    craft.learn("crafting", "crafting/stations", 1, CraftingStations.class);
    craft.bench.player.holding(FakeItem.of("crafting_table"));
    craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.of("crafting_table"), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  /** Opens the table from a right click Paper posts on the block its ray ends on, that block's use denied. */
  static void openOnDeniedBlock(CraftingBench craft) {
    craft.learn("crafting", "crafting/stations", 1, CraftingStations.class);
    craft.bench.player.holding(FakeItem.of("crafting_table"));
    craft.bench.adapt.post(Clicks.onDeniedBlock(craft.bench.player, Hand.MAIN_HAND, UseResult.DEFAULT));
  }

  /** A click that Portable Tables refuses because the player is too hungry to pay for the table. */
  static void refused(CraftingBench craft) {
    craft.bench.player.setFoodLevel(0);
    open(craft);
  }

  static void close(CraftingBench craft) {
    craft.bench.adapt.post(new InventoryCloseEvent(craft.bench.player, InventoryKind.WORKBENCH));
  }
}

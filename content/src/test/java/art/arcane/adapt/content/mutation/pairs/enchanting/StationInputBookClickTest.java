package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * The pair kit's Quick-Click Enchant gesture on the clicks Paper and the mod loaders post for a book dropped on an item.
 * Both report CRAFTING for the anvil inputs and the enchanting slots (Paper's InventoryView.getSlotType, ModEventMaps),
 * so a book there is left to the station; on the player's own rows under the station it is the gesture.
 */
class StationInputBookClickTest {
  @Test
  void aBookOnAnAnvilInputOrTheEnchantingItemIsNotTheGesture() {
    assertThat(EnchantingPairKit.isBookClick(click(InventoryKind.ANVIL, InventoryKind.ANVIL, 0, 0, SlotKind.CRAFTING))).isFalse();
    assertThat(EnchantingPairKit.isBookClick(click(InventoryKind.ANVIL, InventoryKind.ANVIL, 1, 1, SlotKind.CRAFTING))).isFalse();
    assertThat(EnchantingPairKit.isBookClick(click(InventoryKind.ENCHANTING, InventoryKind.ENCHANTING, 0, 0, SlotKind.CRAFTING)))
        .isFalse();
  }

  @Test
  void theSameBookOnThePlayersRowsUnderTheStationIsTheGesture() {
    assertThat(EnchantingPairKit.isBookClick(click(InventoryKind.ANVIL, InventoryKind.PLAYER, 9, 3, SlotKind.CONTAINER))).isTrue();
    assertThat(EnchantingPairKit.isBookClick(click(InventoryKind.ENCHANTING, InventoryKind.PLAYER, 0, 29, SlotKind.QUICKBAR)))
        .isTrue();
  }

  /** A book storing Mending dropped with a left click on a diamond sword. */
  private static InventoryClickEvent click(InventoryKind view, InventoryKind clicked, int slot, int rawSlot, SlotKind kind) {
    return new InventoryClickEvent(mock(PlayerRef.class), view, clicked, slot, rawSlot, kind, ClickKind.LEFT,
        InventoryAction.SWAP_WITH_CURSOR, -1, FakeItem.of("diamond_sword"), Moves.book("mending", 1));
  }
}

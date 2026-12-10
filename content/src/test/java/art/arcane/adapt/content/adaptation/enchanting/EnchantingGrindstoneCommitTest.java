package art.arcane.adapt.content.adaptation.enchanting;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EnchantingGrindstoneCommitTest {
  private final FakeInventory own = new FakeInventory();
  private final FakeInventory grindstone = new FakeInventory();
  private PlayerRef player;
  private ItemRef sword;
  private ItemRef result;

  @BeforeEach
  void start() {
    player = mock(PlayerRef.class);
    when(player.inventory()).thenReturn(own);
    sword = FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 4);
    result = FakeItem.tool("diamond_sword", 1561);
    grindstone.setItem(0, sword);
    grindstone.setItem(2, result);
  }

  @Test
  void aResultOnTheCursorWithTheInputConsumedIsAGrind() {
    EnchantingGrindstones.Pull pull = pull(InventoryAction.PICKUP_ALL);
    grind();
    own.setCursor(result.copy());

    assertThat(EnchantingGrindstones.ground(player, pull)).isTrue();
  }

  @Test
  void aDroppedResultIsAGrind() {
    EnchantingGrindstones.Pull pull = pull(InventoryAction.DROP_ALL_SLOT);
    grind();

    assertThat(EnchantingGrindstones.ground(player, pull)).isTrue();
  }

  @Test
  void anInputStillInTheGrindstoneIsNoGrind() {
    EnchantingGrindstones.Pull pull = pull(InventoryAction.PICKUP_ALL);
    own.setCursor(result.copy());

    assertThat(EnchantingGrindstones.ground(player, pull)).isFalse();
  }

  @Test
  void aRefusedTakeWithTheInputLiftedOutIsNoGrind() {
    EnchantingGrindstones.Pull pull = pull(InventoryAction.MOVE_TO_OTHER_INVENTORY);
    grindstone.setItem(0, null);
    grindstone.setItem(2, null);
    own.setCursor(sword.copy());

    assertThat(EnchantingGrindstones.ground(player, pull)).isFalse();
  }

  @Test
  void anInputLiftedOutBesideATakenResultIsNoGrind() {
    EnchantingGrindstones.Pull pull = pull(InventoryAction.HOTBAR_SWAP);
    grind();
    own.setItem(0, result.copy());
    own.setCursor(sword.copy());

    assertThat(EnchantingGrindstones.ground(player, pull)).isFalse();
  }

  @Test
  void aCancelledClickIsNoGrind() {
    EnchantingGrindstones.Pull pull = pull(InventoryAction.PICKUP_ALL);
    pull.event().setCancelled(true);
    grind();
    own.setCursor(result.copy());

    assertThat(EnchantingGrindstones.ground(player, pull)).isFalse();
  }

  private EnchantingGrindstones.Pull pull(InventoryAction action) {
    InventoryClickEvent click = new InventoryClickEvent(player, InventoryKind.GRINDSTONE, InventoryKind.GRINDSTONE, 2, 2,
        SlotKind.RESULT, ClickKind.LEFT, action, -1, result, FakeItem.empty());
    when(player.openMenuInventory()).thenReturn(grindstone);
    EnchantingGrindstones.Pull pull = EnchantingGrindstones.pull(click, 1);
    assertThat(pull).isNotNull();
    return pull;
  }

  private void grind() {
    grindstone.setItem(0, null);
    grindstone.setItem(2, null);
  }
}

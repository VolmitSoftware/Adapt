package art.arcane.adapt.engine.item;

import art.arcane.adapt.api.item.ItemWear;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ItemWearInPlaceTest {
  private static final int OFF_HAND = 40;

  private FakePlayer player;
  private FakeInventory inventory;

  @BeforeEach
  void start() {
    player = new FakePlayer("Miner", new Loc(new FakeWorld("world"), 0.5D, 64D, 0.5D));
    inventory = new FakeInventory().copyingWrites();
    player.setInventory(inventory);
  }

  @Test
  void wearOnTheHeldToolKeepsTheSameStackInTheHand() {
    inventory.setMainHand(FakeItem.tool("iron_pickaxe", 250));
    ItemRef held = inventory.mainHand();

    assertThat(ItemWear.setDamage(player, inventory.heldSlot(), 7)).isTrue();

    assertThat(inventory.mainHand()).isSameAs(held);
    assertThat(held.damage()).isEqualTo(7);
  }

  @Test
  void aRepairOnTheHeldToolKeepsTheSameStackInTheHand() {
    inventory.setMainHand(FakeItem.tool("iron_pickaxe", 250).withDamage(40));
    ItemRef held = inventory.mainHand();

    assertThat(ItemWear.setDamage(player, inventory.heldSlot(), 25)).isTrue();

    assertThat(inventory.mainHand()).isSameAs(held);
    assertThat(held.damage()).isEqualTo(25);
  }

  @Test
  void theOffHandToolWearsInPlaceToo() {
    inventory.setOffHand(FakeItem.tool("iron_shovel", 250));
    ItemRef held = inventory.offHand();

    assertThat(ItemWear.setDamage(player, OFF_HAND, 3)).isTrue();

    assertThat(inventory.offHand()).isSameAs(held);
    assertThat(held.damage()).isEqualTo(3);
  }

  @Test
  void wearStopsOneShortOfBreaking() {
    inventory.setMainHand(FakeItem.tool("iron_pickaxe", 250).withDamage(245));

    assertThat(ItemWear.setDamage(player, inventory.heldSlot(), 400)).isTrue();

    assertThat(inventory.mainHand().damage()).isEqualTo(249);
    assertThat(inventory.mainHand().isEmpty()).isFalse();
    assertThat(ItemWear.setDamage(player, inventory.heldSlot(), 260)).isFalse();
  }

  @Test
  void unbreakableAndPlainItemsAreLeftAlone() {
    FakeItem unbreakable = FakeItem.tool("iron_pickaxe", 250);
    unbreakable.setUnbreakable(true);
    inventory.setMainHand(unbreakable);
    inventory.setItem(1, FakeItem.of("stone"));

    assertThat(ItemWear.setDamage(player, inventory.heldSlot(), 5)).isFalse();
    assertThat(ItemWear.setDamage(player, 1, 5)).isFalse();

    assertThat(inventory.mainHand().damage()).isZero();
    assertThat(inventory.item(1).damage()).isZero();
  }
}

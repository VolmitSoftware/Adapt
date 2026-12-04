package art.arcane.adapt.content.item;

import art.arcane.adapt.api.item.ItemWear;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;

import java.util.function.Predicate;

/** A tool the player carries in a hand or on the hotbar, for costs paid in its durability without breaking it. */
public final class CarriedTool {
  /** The off hand's inventory slot. */
  public static final int OFF_HAND = 40;
  private static final int HOTBAR = 9;

  private CarriedTool() {
  }

  /**
   * The inventory slot of the first breakable tool of {@code kind} with more than {@code cost} durability left, looked
   * for in the main hand, the off hand, then the hotbar; -1 when there is none.
   */
  public static int find(PlayerRef player, Predicate<ItemRef> kind, int cost) {
    PlayerInventoryRef inventory = player.inventory();
    int held = inventory.heldSlot();
    if (pays(inventory.item(held), kind, cost)) {
      return held;
    }
    if (pays(inventory.offHand(), kind, cost)) {
      return OFF_HAND;
    }
    for (int slot = 0; slot < HOTBAR; slot++) {
      if (slot != held && pays(inventory.item(slot), kind, cost)) {
        return slot;
      }
    }
    return -1;
  }

  /** Takes {@code amount} durability from the tool in {@code slot}; a hand slot wears the way vanilla tool use does. */
  public static void wear(PlayerRef player, int slot, int amount) {
    PlayerInventoryRef inventory = player.inventory();
    if (slot == inventory.heldSlot()) {
      ItemWear.damage(player, EquipmentSlot.MAIN_HAND, amount);
      return;
    }
    if (slot == OFF_HAND) {
      ItemWear.damage(player, EquipmentSlot.OFF_HAND, amount);
      return;
    }
    ItemRef tool = inventory.item(slot);
    if (tool == null || tool.isEmpty() || tool.isUnbreakable() || tool.maxDamage() <= 0) {
      return;
    }
    tool.setDamage(Math.min(tool.maxDamage() - 1, tool.damage() + amount));
    inventory.setItem(slot, tool);
  }

  private static boolean pays(ItemRef item, Predicate<ItemRef> kind, int cost) {
    return item != null && !item.isEmpty() && kind.test(item) && !item.isUnbreakable() && item.maxDamage() > 0
        && item.maxDamage() - item.damage() > cost;
  }
}

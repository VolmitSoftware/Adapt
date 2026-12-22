package art.arcane.adapt.api.item;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * Wear on the items a player holds or wears, taken the way vanilla tool use takes it: Unbreaking applies, other
 * plugins see the item damage, and an item that runs out of durability breaks. Unlike
 * {@link art.arcane.adapt.api.content.SimpleAdaptation#damageHand}, nothing here is an ability cost a cost provider can
 * replace; wrap it in {@code payDurabilityCost} when it should be. Needs a running core.
 */
@ApiStatus.Experimental
public final class ItemWear {
  private ItemWear() {
  }

  /** Damages the item in {@code slot} by {@code amount}; nothing happens for an empty, unbreakable or zero amount. */
  public static void damage(PlayerRef player, EquipmentSlot slot, int amount) {
    if (amount <= 0) {
      return;
    }
    Engine.bridge().abilities().damageItem(Objects.requireNonNull(player, "player"), Objects.requireNonNull(slot, "slot"),
        amount);
  }

  /**
   * Sets the damage of the stack in inventory {@code slot} (the held slot for the main hand, 40 for the off hand) on
   * that stack where it sits, kept between none and one short of breaking. The slot is written only on a platform whose
   * slot reads do not write through, because writing a held stack hands the client a new item and replays the equip
   * animation. No Unbreaking, item damage event or break. True when the damage changed; needs no core.
   */
  public static boolean setDamage(PlayerRef player, int slot, int damage) {
    PlayerInventoryRef inventory = Objects.requireNonNull(player, "player").inventory();
    ItemRef item = inventory.item(slot);
    if (item == null || item.isEmpty() || item.isUnbreakable() || item.maxDamage() <= 0) {
      return false;
    }
    int next = Math.max(0, Math.min(item.maxDamage() - 1, damage));
    if (next == item.damage()) {
      return false;
    }
    item.setDamage(next);
    if (inventory.item(slot).damage() != next) {
      inventory.setItem(slot, item);
    }
    return true;
  }
}

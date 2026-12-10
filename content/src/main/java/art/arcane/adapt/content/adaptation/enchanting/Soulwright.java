package art.arcane.adapt.content.adaptation.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Soul Link, Echo of Knowledge, Arcane Siphon and XP Return: Arcane Siphon's bonus XP for a kill in
 * enchanted gear also charges the killer's Echo of Knowledge book, wherever it sits in the inventory.
 */
public final class Soulwright {
  public static final Id ID = Id.adapt("enchanting/soulwright");
  public static final List<Id> MEMBERS = List.of(EnchantingSoulLink.ID, EnchantingEchoOfKnowledge.ID,
      EnchantingArcaneSiphon.ID, EnchantingXPReturn.ID);
  private static final int STORAGE_SLOTS = 36;

  private Soulwright() {
  }

  /** Charges the first enchanted book {@code killer} carries with {@code bonusXp}: the hands first, then the rest. */
  static void charge(EnchantingArcaneSiphon siphon, PlayerRef killer, double bonusXp) {
    if (!siphon.mastery(killer, ID)
        || !(AdaptApi.content().adaptation(EnchantingEchoOfKnowledge.ID).orElse(null) instanceof EnchantingEchoOfKnowledge echo)) {
      return;
    }
    PlayerInventoryRef inventory = killer.inventory();
    if (EnchantingEchoOfKnowledge.isChargeableBook(inventory.mainHand())) {
      echo.charge(killer, inventory.mainHand(), bonusXp, inventory::setMainHand);
      return;
    }
    if (EnchantingEchoOfKnowledge.isChargeableBook(inventory.offHand())) {
      echo.charge(killer, inventory.offHand(), bonusXp, inventory::setOffHand);
      return;
    }
    for (int slot = 0; slot < STORAGE_SLOTS; slot++) {
      ItemRef item = inventory.item(slot);
      if (EnchantingEchoOfKnowledge.isChargeableBook(item)) {
        int at = slot;
        echo.charge(killer, item, bonusXp, (ItemRef book) -> inventory.setItem(at, book));
        return;
      }
    }
  }
}

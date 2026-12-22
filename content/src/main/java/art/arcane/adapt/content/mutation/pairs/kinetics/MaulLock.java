package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/**
 * The lock Hurled Maul puts on the mace left in its slot: the item's data carries the throw's id. The lock holds only
 * while that throw is live; a tag whose throw is gone (a restart, a crash, a lost return) is dead and comes off on sight.
 */
final class MaulLock {
  static final DataKey<String> THROW = DataKey.adapt("hurled_maul_throw", DataCodecs.STRING);
  private final Predicate<String> live;

  MaulLock(Predicate<String> live) {
    this.live = live;
  }

  /** Whether {@code item} is a mace held by a throw in flight. */
  boolean locked(@Nullable ItemRef item) {
    String id = id(item);
    return id != null && live.test(id);
  }

  /** Whether {@code item} carries a throw tag whose throw is gone. */
  boolean dead(@Nullable ItemRef item) {
    String id = id(item);
    return id != null && !live.test(id);
  }

  static boolean tagged(@Nullable ItemRef item) {
    return id(item) != null;
  }

  static @Nullable String id(@Nullable ItemRef item) {
    return item == null || item.isEmpty() ? null : item.data().get(THROW);
  }

  /** A copy of {@code item} locked to the throw {@code id}. */
  static ItemRef lock(ItemRef item, String id) {
    ItemRef locked = item.copy();
    locked.data().set(THROW, id);
    return locked;
  }

  /** A copy of {@code item} without any throw tag. */
  static ItemRef strip(ItemRef item) {
    ItemRef plain = item.copy();
    plain.data().remove(THROW);
    return plain;
  }

  /** Takes every dead tag off the player's slots, off hand and cursor. */
  void stripAll(PlayerRef player) {
    PlayerInventoryRef inventory = player.inventory();
    stripDead(inventory);
    if (dead(inventory.offHand())) {
      inventory.setOffHand(strip(inventory.offHand()));
    }
    if (dead(inventory.cursor())) {
      inventory.setCursor(strip(inventory.cursor()));
    }
  }

  /** Takes every dead tag off the slots of {@code inventory}. */
  void stripDead(@Nullable InventoryRef inventory) {
    if (inventory == null) {
      return;
    }
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef item = inventory.item(slot);
      if (dead(item)) {
        inventory.setItem(slot, strip(item));
      }
    }
  }
}

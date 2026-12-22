package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBoneHarvest;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.item.ItemRef;
import org.jetbrains.annotations.Nullable;

/** Bone Harvest globes kept as items, so the workbench can press and use them. */
final class Globes {
  /** The slot {@link #slot} names for the off hand, which has no storage index on every platform. */
  static final int OFF_HAND = -2;
  private static final DataKey<Byte> KIND = DataKey.adapt("kept_globe", DataCodecs.BYTE);
  private static final byte BLOOD = 1;
  private static final byte BONE = 2;

  private Globes() {
  }

  /** A blood or bone globe that stays an item. */
  static ItemRef create(boolean blood) {
    ItemRef globe = TragoulBoneHarvest.globe(blood);
    if (!globe.isEmpty()) {
      globe.data().set(KIND, blood ? BLOOD : BONE);
    }
    return globe;
  }

  /** True for a kept blood globe, false for a bone globe, null for anything else. */
  static @Nullable Boolean blood(@Nullable ItemRef item) {
    Byte kind = item == null || item.isEmpty() ? null : item.data().get(KIND);
    return kind == null ? null : kind == BLOOD;
  }

  /**
   * Where the globe a craft spends sits: the off hand when it holds a kept globe, else, when {@code inventoryAllowed},
   * the first inventory slot holding one, else -1.
   */
  static int slot(PlayerInventoryRef inventory, boolean inventoryAllowed) {
    if (blood(inventory.offHand()) != null) {
      return OFF_HAND;
    }
    if (inventoryAllowed) {
      for (int slot = 0; slot < inventory.size(); slot++) {
        if (blood(inventory.item(slot)) != null) {
          return slot;
        }
      }
    }
    return -1;
  }

  static ItemRef at(PlayerInventoryRef inventory, int slot) {
    return slot == OFF_HAND ? inventory.offHand() : inventory.item(slot);
  }

  static void put(PlayerInventoryRef inventory, int slot, @Nullable ItemRef item) {
    ItemRef value = item == null ? AdaptApi.platform().host().items().empty() : item;
    if (slot == OFF_HAND) {
      inventory.setOffHand(value);
    } else {
      inventory.setItem(slot, value);
    }
  }
}

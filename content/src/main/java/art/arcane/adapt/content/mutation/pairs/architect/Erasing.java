package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.ArchitectFlyIns;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

/** Handing an erased block back the way Mason's Eraser does: into the inventory, any overflow dropped at the block. */
final class Erasing {
  private Erasing() {
  }

  /** Gives {@code amount} of {@code type} to the player; the rest drops at {@code at}. False for a type with no item. */
  static boolean giveBack(PlayerRef player, Id type, BlockRef at, int amount) {
    ItemOps items = AdaptApi.platform().host().items();
    if (type.isAir() || !items.isItem(type) || amount <= 0) {
      return false;
    }
    give(player, items.create(type, amount), at);
    return true;
  }

  static boolean giveBack(PlayerRef player, Id type, BlockRef at) {
    return giveBack(player, type, at, 1);
  }

  static void give(PlayerRef player, ItemRef item, BlockRef at) {
    ArchitectFlyIns.toPlayer(item, at.center(), player);
    for (ItemRef overflow : player.inventory().addItem(item)) {
      if (overflow != null && !overflow.isEmpty()) {
        at.world().dropItemNaturally(at.center().position(), overflow);
      }
    }
  }
}

package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.adaptation.architect.ArchitectFlyIns;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.List;

/** Handing an erased block back the way Mason's Eraser does: into the inventory, any overflow dropped at the block. */
final class Erasing {
  private static final Id AIR = Id.minecraft("air");
  private static final List<String> COUNTS = List.of("candles", "pickles", "layers", "eggs", "flower_amount",
      "segment_amount");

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

  /**
   * Removes {@code block} and gives back the items it holds: two slabs for a double slab, every candle, pickle, layer,
   * egg or petal, and the item a wall torch or crop places from. False, with the block left standing, for a block that
   * holds more than its item carries back (any block entity or block data, such as a filled chest, a banner or an
   * elevator) or that has no item.
   */
  static boolean erase(PlayerRef player, BlockRef block) {
    ItemOps items = AdaptApi.platform().host().items();
    BlockStateRef state = block.state();
    Id item = state.placementItem();
    if (block.isAir() || keeps(block) || TemporaryBlocks.isHeld(block) || item == null || item.isAir()
        || !items.isItem(item) || ("cake".equals(item.path()) && !"0".equals(state.property("bites")))
        || !ProtectionProbes.attemptBlockBreakProbe(player, block) || !state.type().equals(block.type())) {
      return false;
    }
    block.setType(AIR, true);
    if (state.type().equals(block.type())) {
      return false;
    }
    give(player, items.create(item, held(state)), block);
    return true;
  }

  /** Whether the block carries anything a plain item of it would lose. */
  static boolean keeps(BlockRef block) {
    return block.blockEntityData() != null || block.hasData() || block.container() != null
        || block.blockInventory() != null || block.campfire().isPresent();
  }

  /** How many items the block state stands for: a double slab is two, a block of three candles three. */
  static int held(BlockStateRef state) {
    if ("double".equals(state.property("type"))) {
      return 2;
    }
    for (String count : COUNTS) {
      String value = state.property(count);
      if (value != null) {
        try {
          return Math.max(1, Integer.parseInt(value));
        } catch (NumberFormatException ignored) {
          return 1;
        }
      }
    }
    return 1;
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

package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

/** The shovel and ground reads Earthswim and Rolling Loam share. */
final class DiggerKit {
  private static final int HOTBAR = 9;
  private static final int REACH_DOWN = 2;

  private DiggerKit() {
  }

  /** The first hotbar slot holding a shovel, or -1. */
  static int shovelSlot(PlayerRef player) {
    for (int slot = 0; slot < HOTBAR; slot++) {
      if (ItemKinds.isShovel(player.inventory().item(slot))) {
        return slot;
      }
    }
    return -1;
  }

  /** Wears the hotbar shovel by {@code amount}, breaking it at the end of its life; false without a shovel. */
  static boolean wear(PlayerRef player, int amount) {
    int slot = shovelSlot(player);
    if (slot < 0) {
      return false;
    }
    ItemRef shovel = player.inventory().item(slot);
    shovel.setDamage(shovel.damage() + Math.max(0, amount));
    if (shovel.maxDamage() > 0 && shovel.damage() >= shovel.maxDamage()) {
      player.inventory().clear(slot);
    } else {
      player.inventory().setItem(slot, shovel);
    }
    return true;
  }

  /** Dirt, sand, gravel and the rest of the shovel's soft list, that nobody placed and no farm made. */
  static boolean naturalSoft(BlockRef block) {
    return ExcavationBlocks.isShovelable(block.type()) && !block.isLiquid() && !XpProvenance.isPlayerPlaced(block)
        && !Mutations.farmed(block);
  }

  /** The block under the feet at {@code feet}'s column, when it is natural soft ground. */
  static boolean softUnder(Loc feet) {
    return naturalSoft(feet.world().blockAt(feet.blockX(), feet.blockY() - 1, feet.blockZ()));
  }

  /**
   * The y of the walkable floor in column {@code x}, {@code z}: the highest solid block from one above {@code fromY}
   * down {@code REACH_DOWN} below it, with two clear blocks over it. Null at fluid, in the open air or under a low roof.
   */
  static @Nullable Integer floorY(WorldRef world, int x, int z, int fromY) {
    for (int y = fromY + 1; y >= fromY - REACH_DOWN; y--) {
      BlockRef block = world.blockAt(x, y, z);
      if (block.isLiquid()) {
        return null;
      }
      if (block.isSolid() && !block.isPassable()) {
        return world.blockAt(x, y + 1, z).isPassable() && !world.blockAt(x, y + 1, z).isLiquid()
            && world.blockAt(x, y + 2, z).isPassable() ? y : null;
      }
    }
    return null;
  }
}

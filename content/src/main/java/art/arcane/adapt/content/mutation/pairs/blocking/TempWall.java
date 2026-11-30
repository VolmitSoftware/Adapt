package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocks an ability raises for a short while and takes down again. While they stand they cannot be broken, pushed
 * or blown up, so they never drop. The owner forwards its block events here.
 */
final class TempWall {
  private final Set<Spot> standing = ConcurrentHashMap.newKeySet();

  /** Raises {@code type} at the block where the player may build; false when the spot is taken or protected. */
  boolean raise(PairAbility<?> owner, PlayerRef player, BlockRef block, Id type) {
    if (!block.type().isAir() || !owner.canBlockPlace(player, block.location())) {
      return false;
    }
    block.setType(type, false);
    standing.add(Spot.of(block));
    return true;
  }

  /** Takes the block down; true when it still stood as {@code type}. */
  boolean lower(BlockRef block, Id type) {
    if (!standing.remove(Spot.of(block))) {
      return false;
    }
    if (!type.equals(block.type())) {
      return false;
    }
    block.setType(Id.minecraft("air"), false);
    return true;
  }

  boolean stands(BlockRef block) {
    return standing.contains(Spot.of(block));
  }

  void guard(BlockBreakEvent e) {
    if (stands(e.block())) {
      e.setCancelled(true);
    }
  }

  void guard(BlockPistonEvent e) {
    for (BlockRef block : e.blocks()) {
      if (stands(block)) {
        e.setCancelled(true);
        return;
      }
    }
  }

  void spare(List<BlockRef> exploded) {
    exploded.removeIf(this::stands);
  }

  void clear() {
    standing.clear();
  }

  private record Spot(WorldRef world, BlockPos pos) {
    static Spot of(BlockRef block) {
      return new Spot(block.world(), block.pos());
    }
  }
}

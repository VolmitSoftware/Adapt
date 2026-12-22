package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Map;

/** One finished Echo Mason replay: the paid blocks with their cost, and the free halves laid with them. */
final class MasonReplay {
  private static final Id AIR = Id.minecraft("air");
  private final List<BlockRef> blocks;
  private final Map<BlockRef, Id> costs;
  private final List<BlockRef> halves;

  MasonReplay(List<BlockRef> blocks, Map<BlockRef, Id> costs, List<BlockRef> halves) {
    this.blocks = blocks;
    this.costs = costs;
    this.halves = halves;
  }

  boolean isEmpty() {
    return blocks.isEmpty();
  }

  boolean contains(BlockRef block) {
    MasonPlan.Spot spot = MasonPlan.Spot.of(block);
    for (BlockRef laid : blocks) {
      if (MasonPlan.Spot.of(laid).equals(spot)) {
        return true;
      }
    }
    for (BlockRef laid : halves) {
      if (MasonPlan.Spot.of(laid).equals(spot)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Takes back every block of the replay still as it was laid, other than {@code broken} (whose own break returns it),
   * returning one of what each cost; free halves go with their piece. Returns how many paid blocks came back.
   */
  int erase(PairAbility<?> owner, PlayerRef player, BlockRef broken) {
    MasonPlan.Spot skip = MasonPlan.Spot.of(broken);
    boolean brokeHalf = false;
    for (BlockRef half : halves) {
      brokeHalf |= MasonPlan.Spot.of(half).equals(skip);
    }
    int erased = 0;
    for (BlockRef block : blocks) {
      Id item = costs.get(block);
      boolean sameAsBroken = brokeHalf && block.type().equals(broken.type()) && Math.abs(block.x() - broken.x())
          + Math.abs(block.y() - broken.y()) + Math.abs(block.z() - broken.z()) == 1;      if (item == null || MasonPlan.Spot.of(block).equals(skip) || sameAsBroken || block.isAir()
          || !item.equals(block.state().placementItem()) || !owner.canBlockBreak(player, block.location())
          || !ProtectionProbes.attemptBlockBreakProbe(player, block)) {
        continue;
      }
      block.setType(AIR, false);
      Erasing.giveBack(player, item, block);
      erased++;
    }
    for (BlockRef half : halves) {
      if (!MasonPlan.Spot.of(half).equals(skip) && !half.isAir() && owner.canBlockBreak(player, half.location())) {
        half.setType(AIR, false);
      }
    }
    return erased;
  }
}

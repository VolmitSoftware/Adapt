package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** A Veinminer-style chain over blocks that are not ore, with the drops sent to the miner's inventory. */
final class SoftVeins {
  private static final Id AIR = Id.minecraft("air");
  private static final int RADIUS = 8;

  private SoftVeins() {
  }

  /** The blocks joined to {@code origin} that {@code family} accepts, within a few blocks, without the origin. */
  static List<BlockRef> connected(Adaptation<?> owner, PlayerRef player, BlockRef origin, Predicate<Id> family, int limit) {
    List<BlockRef> found = new ArrayList<>(Math.max(0, limit));
    Set<BlockRef> seen = new HashSet<>();
    Deque<BlockRef> queue = new ArrayDeque<>();
    queue.add(origin);
    seen.add(origin);
    while (!queue.isEmpty() && found.size() < limit) {
      BlockRef current = queue.poll();
      for (int x = -1; x <= 1 && found.size() < limit; x++) {
        for (int y = -1; y <= 1 && found.size() < limit; y++) {
          for (int z = -1; z <= 1 && found.size() < limit; z++) {
            BlockRef next = current.relative(x, y, z);
            if (Math.abs(next.x() - origin.x()) > RADIUS || Math.abs(next.y() - origin.y()) > RADIUS
                || Math.abs(next.z() - origin.z()) > RADIUS || !seen.add(next) || !family.test(next.type())
                || Mutations.farmed(next) || !owner.canBlockBreak(player, next.location())) {
              continue;
            }
            found.add(next);
            queue.add(next);
          }
        }
      }
    }
    return found;
  }

  /** Breaks each block that still matches, a durability point each, and puts its drops in the miner's inventory. */
  static int harvest(PlayerRef player, List<BlockRef> blocks, Predicate<Id> family) {
    int broken = 0;
    for (BlockRef block : blocks) {
      ItemRef tool = player.inventory().mainHand();
      if (!player.isOnline() || !ItemKinds.isPickaxe(tool) || !BonusBreaks.canCharge(tool, 1)) {
        break;
      }
      if (!family.test(block.type()) || !ProtectionProbes.attemptBlockBreakProbe(player, block)) {
        continue;
      }
      List<ItemRef> drops = block.drops(tool, player);
      block.setType(AIR, true);
      for (ItemRef drop : drops) {
        for (ItemRef left : player.inventory().addItem(drop)) {
          player.world().dropItem(player.location().position(), left);
        }
      }
      if (!tool.isUnbreakable() && tool.maxDamage() > 0) {
        tool.setDamage(tool.damage() + 1);
        player.inventory().setMainHand(tool);
      }
      broken++;
    }
    return broken;
  }
}

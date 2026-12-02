package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeAutosmelt;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Breaks the blocks a thrown skull's blast reaches for its thrower, drops into their inventory. */
final class SkullBlocks {
  private SkullBlocks() {
  }

  /**
   * Breaks every cell {@code breakable} accepts that the thrower may break and did not place, mined as if with
   * {@code tool}; drops go to the thrower, raw ore smelted when {@code smelt}. Returns the blocks broken.
   */
  static int dig(PairAbility<?> owner, PlayerRef player, List<BlockRef> cells, Predicate<Id> breakable, Id tool,
                 boolean smelt) {
    ItemRef pick = NetherKit.item(tool, 1);
    int broken = 0;
    for (BlockRef cell : cells) {
      Id type = cell.type();
      if (cell.isAir() || !breakable.test(type) || Mutations.farmed(cell) || !owner.canBlockBreak(player, cell.location())
          || !ProtectionProbes.attemptBlockBreakProbe(player, cell)) {
        continue;
      }
      List<ItemRef> drops = cell.drops(pick, player);
      cell.setType(Id.minecraft("air"), true);
      for (ItemRef drop : drops) {
        NetherKit.give(player, smelt ? smelted(type, drop) : drop);
      }
      broken++;
    }
    return broken;
  }

  /**
   * {@link #dig} as a staged wave from the first cell outward where the client draws one, each block breaking in turn
   * with its drops flying to the thrower; the plain dig elsewhere. Returns the cells the wave takes.
   */
  static int wave(PairAbility<?> owner, PlayerRef player, List<BlockRef> cells, Predicate<Id> breakable, Id tool,
                  boolean smelt) {
    if (!BreakWavePort.current().available()) {
      return dig(owner, player, cells, breakable, tool, smelt);
    }
    List<BlockRef> ordered = new ArrayList<>();
    for (BlockRef cell : cells) {
      if (!cell.isAir() && breakable.test(cell.type()) && !Mutations.farmed(cell)
          && owner.canBlockBreak(player, cell.location()) && ProtectionProbes.attemptBlockBreakProbe(player, cell)) {
        ordered.add(cell);
      }
    }
    if (ordered.isEmpty()) {
      return 0;
    }
    ItemRef pick = NetherKit.item(tool, 1);
    BreakWaveSpec spec = new BreakWaveSpec(2, 2, (BlockRef cell) -> {
      Id type = cell.type();
      if (cell.isAir()) {
        return;
      }
      List<ItemRef> drops = cell.drops(pick, player);
      cell.setType(Id.minecraft("air"), true);
      for (ItemRef drop : drops) {
        NetherKit.giveFlying(player, smelt ? smelted(type, drop) : drop, cell.center());
      }
    }, null);
    return BreakWavePort.current().start(player, ordered, spec) ? ordered.size()
        : dig(owner, player, ordered, breakable, tool, smelt);
  }

  private static ItemRef smelted(Id ore, ItemRef drop) {
    Id raw = PickaxeAutosmelt.getRawDropFor(ore);
    Id ingot = PickaxeAutosmelt.getIngotFor(ore);
    return raw != null && ingot != null && raw.equals(drop.type()) ? drop.copyAs(ingot) : drop;
  }
}

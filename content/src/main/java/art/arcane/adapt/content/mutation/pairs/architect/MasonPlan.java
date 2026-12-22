package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The cells one Echo Mason replay lays, in recorded order. A cell the player may not build in is refused and counted;
 * a two-block piece goes in only when both its cells are open and allowed; a block that is not solid goes in only when
 * something stands beside it or is laid before it, so nothing whose support was refused floats.
 */
final class MasonPlan {
  private static final Id AIR = Id.minecraft("air");
  private static final BlockFace[] SIDES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST,
      BlockFace.WEST};
  private final PairAbility<?> owner;
  private final PlayerRef player;
  private final List<ArchitectPattern.Placement> steps = new ArrayList<>();
  private final Map<Spot, ArchitectPattern.Placement> partners = new HashMap<>();
  private final Set<Spot> planned = new HashSet<>();
  private int refused;

  /** A block position in one world, as a key that does not depend on how the platform compares block handles. */
  record Spot(java.util.UUID world, int x, int y, int z) {
    static Spot of(BlockRef block) {
      return new Spot(block.world().uid(), block.x(), block.y(), block.z());
    }
  }

  MasonPlan(PairAbility<?> owner, PlayerRef player) {
    this.owner = owner;
    this.player = player;
  }

  void add(List<ArchitectPattern.Placement> placements) {
    for (ArchitectPattern.Placement placement : placements) {
      BlockRef cell = placement.block();
      Spot spot = Spot.of(cell);
      if (planned.contains(spot) || !open(cell)) {
        continue;
      }
      if (!allowed(cell)) {
        refused++;
        continue;
      }
      ArchitectPattern.Placement partner = ArchitectPattern.partner(placement);
      if (partner != null && (planned.contains(Spot.of(partner.block())) || !open(partner.block())
          || !allowed(partner.block()))) {
        refused++;
        continue;
      }
      if (!placement.state().isSolid() && !supported(cell)) {
        refused++;
        continue;
      }
      steps.add(placement);
      planned.add(spot);
      if (partner != null) {
        partners.put(spot, partner);
        planned.add(Spot.of(partner.block()));
      }
    }
  }

  private boolean allowed(BlockRef cell) {
    return owner.canBlockPlace(player, cell.location());
  }

  private static boolean open(BlockRef cell) {
    return cell.isAir() || cell.isReplaceable();
  }

  private boolean supported(BlockRef cell) {
    for (BlockFace side : SIDES) {
      BlockRef beside = cell.relative(side);
      if (planned.contains(Spot.of(beside)) || !(beside.isAir() || beside.isLiquid())) {
        return true;
      }
    }
    return false;
  }

  int size() {
    return steps.size();
  }

  boolean isEmpty() {
    return steps.isEmpty();
  }

  int refused() {
    return refused;
  }

  void into(BuildBatch.Builder batch) {
    for (ArchitectPattern.Placement step : steps) {
      batch.place(step.block(), step.state());
    }
  }

  /**
   * Lays the other half of every two-block piece whose paid half stands, free, as the item placed both; a half whose
   * partner cannot go in is taken back and its item returned, so a piece is both halves or neither.
   */
  List<BlockRef> partners(Set<BlockRef> laid) {
    List<BlockRef> done = new ArrayList<>();
    for (BlockRef half : laid) {
      ArchitectPattern.Placement partner = partners.get(Spot.of(half));
      if (partner == null) {
        continue;
      }
      BlockRef cell = partner.block();
      if (open(cell) && allowed(cell) && ProtectionProbes.attemptBlockPlaceProbe(player, cell)) {
        cell.setState(partner.state(), true);
        if (cell.type().equals(partner.state().type())) {
          XpProvenance.recordPlacement(cell, player);
          done.add(cell);
          continue;
        }
      }
      Id item = half.state().placementItem();
      half.setType(AIR, false);
      if (item != null) {
        Erasing.giveBack(player, item, half);
      }
    }
    return done;
  }

  /** What each laid block cost, by block. */
  Map<BlockRef, Id> costs(Set<BlockRef> laid) {
    Map<BlockRef, Id> costs = new LinkedHashMap<>();
    for (ArchitectPattern.Placement step : steps) {
      for (BlockRef block : laid) {
        if (Spot.of(block).equals(Spot.of(step.block())) && block.type().equals(step.state().type())) {
          Id item = step.state().placementItem();
          if (item != null) {
            costs.put(block, item);
          }
        }
      }
    }
    return costs;
  }

  /** The item of the first planned block the replay did not lay, the one it ran out of. */
  @Nullable Id firstMissing(Set<BlockRef> laid) {
    Set<Spot> placed = new HashSet<>();
    for (BlockRef block : laid) {
      placed.add(Spot.of(block));
    }
    for (ArchitectPattern.Placement step : steps) {
      if (!placed.contains(Spot.of(step.block())) && open(step.block())) {
        return step.state().placementItem();
      }
    }
    return null;
  }
}

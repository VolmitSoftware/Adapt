package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;

/** Placement rules the Axes and Architect pair shares: open cells, occupied cells, payment and straight block lines. */
final class AxesArchitectBuild {
  private AxesArchitectBuild() {
  }

  /** Air or a block a placement replaces, such as grass or snow, inside the world's height and border. */
  static boolean open(BlockRef block) {
    WorldRef world = block.world();
    return block.y() >= world.minHeight() && block.y() < world.maxHeight() && world.isInsideBorder(block.center().position())
        && (block.isAir() || block.isReplaceable());
  }

  /** Whether a creature, a player or a hanging frame or painting stands in the cell, as vanilla placement refuses. */
  static boolean occupied(BlockRef block) {
    Box cell = new Box(block.x(), block.y(), block.z(), block.x() + 1D, block.y() + 1D, block.z() + 1D);
    for (EntityRef entity : block.world().entitiesIn(cell.expand(2D), AxesArchitectBuild::blocksPlacement)) {
      if (entity.boundingBox().overlaps(cell)) {
        return true;
      }
    }
    return false;
  }

  private static boolean blocksPlacement(EntityRef entity) {
    if (entity.has(EntityTrait.DISPLAY)) {
      return false;
    }
    String path = entity.type().path();
    return entity instanceof LivingRef || path.endsWith("item_frame") || path.equals("painting");
  }

  /** Pays from hands and inventory, then the bundles, backpacks and shulker boxes the player carries. */
  static ArchitectSupplyPayment payment(PlayerRef player) {
    return new ArchitectSupplyPayment(player, ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class));
  }

  /** The cells of a straight 3D line from {@code from} to {@code to}, both ends included, one cell per step. */
  static List<BlockRef> line(BlockRef from, BlockRef to) {
    int dx = to.x() - from.x();
    int dy = to.y() - from.y();
    int dz = to.z() - from.z();
    int steps = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
    List<BlockRef> cells = new ArrayList<>(steps + 1);
    WorldRef world = from.world();
    for (int step = 0; step <= steps; step++) {
      double share = steps == 0 ? 0D : (double) step / steps;
      cells.add(world.blockAt(from.x() + (int) Math.round(dx * share), from.y() + (int) Math.round(dy * share),
          from.z() + (int) Math.round(dz * share)));
    }
    return cells;
  }
}

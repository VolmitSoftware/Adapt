package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/** The sunken containers Deep Salvager works on: waterlogged, or with water on a side. */
final class SeaborneSalvage {
  private static final Id WATER = Id.minecraft("water");
  private static final List<BlockFace> FACES = List.of(BlockFace.UP, BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH,
      BlockFace.WEST, BlockFace.DOWN);

  private SeaborneSalvage() {
  }

  static boolean submerged(BlockRef block) {
    if ("true".equals(block.state().property("waterlogged"))) {
      return true;
    }
    for (BlockFace face : FACES) {
      if (WATER.equals(block.relative(face).type())) {
        return true;
      }
    }
    return false;
  }
}

package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectElevator;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/** Telling Elevator blocks apart, for abilities that keep their own record of the elevators a player placed. */
final class Elevators {
  private static final Id NOTE_BLOCK = Id.minecraft("note_block");

  private Elevators() {
  }

  /** True when {@code item} is an Elevator block item. */
  static boolean isElevatorItem(@Nullable ItemRef item) {
    if (item == null || item.isEmpty() || !NOTE_BLOCK.equals(item.type())) {
      return false;
    }
    ArchitectElevator elevator = ArchitectBuilds.find(ArchitectElevator.ID, ArchitectElevator.class);
    return elevator != null && elevator.getElevatorItem().isSimilar(item.copyWithAmount(1));
  }

  /** The Elevator under {@code feet}, one or two blocks lower, or null. */
  static @Nullable BlockRef under(BlockRef feet) {
    for (BlockRef block : List.of(feet, feet.relative(BlockFace.DOWN), feet.relative(BlockFace.DOWN, 2))) {
      if (ArchitectElevator.isElevator(block)) {
        return block;
      }
    }
    return null;
  }

  /** The elevator {@code owner} placed under {@code feet} or one block lower, or null. */
  static @Nullable BlockRef under(PlacedBlocks elevators, BlockRef feet, UUID owner) {
    for (BlockRef block : List.of(feet, feet.relative(BlockFace.DOWN), feet.relative(BlockFace.DOWN, 2))) {
      if (NOTE_BLOCK.equals(block.type()) && elevators.placedBy(block, owner)) {
        return block;
      }
    }
    return null;
  }
}

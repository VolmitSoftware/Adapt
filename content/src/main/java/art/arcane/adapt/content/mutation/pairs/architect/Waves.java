package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Taking a group of blocks down in order: a staged break wave where the platform plays one, all at once elsewhere. */
final class Waves {
  private Waves() {
  }

  /** A second placement of the same material at this location does not belong to an earlier wave. */
  static void erase(PlayerRef player, List<BlockRef> ordered, PlacedBlocks placed, Consumer<BlockRef> each) {
    Map<BlockPos, PlacedBlocks.Placement> expected = new HashMap<>();
    for (BlockRef block : ordered) {
      expected.put(block.pos(), placed.at(block));
    }
    run(player, ordered, block -> {
      PlacedBlocks.Placement mark = expected.get(block.pos());
      if (mark != null && mark.owner().equals(player.uuid()) && placed.at(block) == mark) {
        each.accept(block);
      }
    });
  }

  static void run(PlayerRef player, List<BlockRef> ordered, Consumer<BlockRef> each) {
    BreakWavePort waves = BreakWavePort.current();
    if (!waves.available() || !waves.start(player, ordered, new BreakWaveSpec(1, 4, each, null))) {
      ordered.forEach(each);
    }
  }
}

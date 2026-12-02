package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.function.Consumer;

/** Taking a group of blocks down in order: a staged break wave where the platform plays one, all at once elsewhere. */
final class Waves {
  private Waves() {
  }

  static void run(PlayerRef player, List<BlockRef> ordered, Consumer<BlockRef> each) {
    BreakWavePort waves = BreakWavePort.current();
    if (!waves.available() || !waves.start(player, ordered, new BreakWaveSpec(1, 4, each, null))) {
      ordered.forEach(each);
    }
  }
}

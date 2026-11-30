package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSpelunker;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** A bounded ore sweep around a block and the colored outline the Excavation abilities show for what it finds. */
final class Ores {
  static final int MAX_CHECKS = 4096;

  private Ores() {
  }

  /** The nearest ores within {@code radius} of {@code center}, at most {@code limit}, reading at most {@link #MAX_CHECKS} blocks. */
  static List<BlockRef> near(BlockRef center, int radius, int limit) {
    WorldRef world = center.world();
    List<BlockRef> found = new ArrayList<>();
    int checks = 0;
    for (int dx = -radius; dx <= radius && checks < MAX_CHECKS; dx++) {
      for (int dy = -radius; dy <= radius && checks < MAX_CHECKS; dy++) {
        for (int dz = -radius; dz <= radius && checks < MAX_CHECKS; dz++) {
          checks++;
          int y = center.y() + dy;
          if (y < world.minHeight() || y >= world.maxHeight()) {
            continue;
          }
          BlockRef block = world.blockAt(center.x() + dx, y, center.z() + dz);
          if (ItemKinds.isOre(block.state())) {
            found.add(block);
          }
        }
      }
    }
    found.sort(Comparator.comparingInt((BlockRef block) -> Math.abs(block.x() - center.x())
        + Math.abs(block.y() - center.y()) + Math.abs(block.z() - center.z())));
    return found.size() > limit ? new ArrayList<>(found.subList(0, limit)) : found;
  }

  /** Outlines {@code ores} in their Spelunker colors for {@code player} only, {@code pulses} times, {@code period} ticks apart. */
  static void show(Adaptation<?> owner, PlayerRef player, List<BlockRef> ores, int pulses, int period) {
    for (int pulse = 0; pulse < Math.max(1, pulses); pulse++) {
      AdaptApi.scheduler().runEntity(player, () -> {
        for (BlockRef ore : ores) {
          Fx.now(owner, ore.center(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player).only(player)
              .dustBurst(ExcavationSpelunker.markerColor(ore.type()), 6, 0.35D, 1.2F);
        }
      }, (long) pulse * Math.max(1, period));
    }
  }
}

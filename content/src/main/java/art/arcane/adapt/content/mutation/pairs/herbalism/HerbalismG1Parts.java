package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismReplant;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Pieces several Herbalism abilities share: a per-player food tally and a Harvest Moon harvest run by an ability. */
final class HerbalismG1Parts {
  private HerbalismG1Parts() {
  }

  /** How many of each food each player has made themselves, kept while the server runs. */
  static final class Tally {
    private static final int CAP = 576;
    private final Map<UUID, Map<Id, Integer>> counts = new ConcurrentHashMap<>();

    int of(PlayerRef player, Id food) {
      Map<Id, Integer> foods = counts.get(player.uuid());
      return foods == null ? 0 : foods.getOrDefault(food, 0);
    }

    /** Adds {@code delta} of {@code food}, kept between 0 and a cap. */
    void add(PlayerRef player, Id food, int delta) {
      Map<Id, Integer> foods = counts.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>());
      int next = Math.max(0, Math.min(CAP, foods.getOrDefault(food, 0) + delta));
      if (next <= 0) {
        foods.remove(food);
      } else {
        foods.put(food, next);
      }
    }
  }

  /**
   * Harvests and replants {@code crop} as the player's Harvest Moon would, handing the produce to {@code sink} instead
   * of dropping it when one is given; true when it did. Pays no skill XP.
   */
  static boolean harvest(Adaptation<?> moon, PlayerRef player, BlockRef crop, ItemRef tool,
                         @Nullable Consumer<List<ItemRef>> sink) {
    HerbalismHarvest harvest = new HerbalismHarvest(moon, HerbalismReplant.MATERIALS, (BlockRef b) -> false,
        (PlayerRef p, boolean replanted) -> {
        });
    return harvest.harvest(player, crop, tool, sink);
  }

  /** The mature crops within {@code radius} blocks of {@code center} and one block above or below it. */
  static List<BlockRef> matureAround(BlockRef center, int radius) {
    List<BlockRef> crops = new ArrayList<>();
    for (int dx = -radius; dx <= radius; dx++) {
      for (int dz = -radius; dz <= radius; dz++) {
        for (int dy = -1; dy <= 1; dy++) {
          BlockRef block = center.relative(dx, dy, dz);
          if (HerbalismHarvest.isMature(block)) {
            crops.add(block);
          }
        }
      }
    }
    return crops;
  }

  /** Hands {@code items} to the player, dropping what does not fit at their feet. */
  static void give(PlayerRef player, List<ItemRef> items) {
    for (ItemRef item : items) {
      if (item == null || item.isEmpty() || item.amount() <= 0) {
        continue;
      }
      for (ItemRef rest : player.inventory().addItem(item)) {
        player.world().dropItem(player.location().position(), rest);
      }
    }
  }
}

package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;

/**
 * The order the Excavation and Crafting pair works the drops of a shovel dig: the kiln first, so sand it can fire is
 * not stored as sand, then the satchel. Both abilities hear the dig through every route (the drop event, plane breaks and
 * shaft digs); whichever hears it first runs both stages, and the second finds nothing left to do.
 */
final class SpoilDrops {
  static final int KILN = 0;
  static final int SATCHEL = 1;
  private static final Map<Integer, Stage> STAGES = new ConcurrentSkipListMap<>();

  private SpoilDrops() {
  }

  /** One ability's share of a dig's drops. It removes or converts the entries it takes. */
  @FunctionalInterface
  interface Stage {
    void work(PlayerRef player, Loc at, boolean farmed, List<ItemEntityRef> items);
  }

  static Subscription stage(int order, Stage stage) {
    STAGES.put(order, stage);
    return () -> STAGES.remove(order, stage);
  }

  static void run(PlayerRef player, Loc at, boolean farmed, List<ItemEntityRef> items) {
    for (Stage stage : STAGES.values()) {
      if (items.isEmpty()) {
        return;
      }
      stage.work(player, at, farmed, items);
    }
  }
}

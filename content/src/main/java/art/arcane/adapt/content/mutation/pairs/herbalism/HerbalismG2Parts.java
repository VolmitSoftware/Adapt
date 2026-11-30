package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismField;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Watching which crops a Harvest Moon sweep took, for the abilities that act on its harvests. */
final class HerbalismG2Parts {
  /** Ticks after the click by which the sweep has harvested and replanted. */
  static final long REPLANT_SETTLE_TICKS = 2L;
  private static final int SWEEP_SCAN_BUDGET = 8192;

  private HerbalismG2Parts() {
  }

  /** A mature crop seen before a harvest, and the type it was. */
  record Watched(BlockRef block, Id type) {
  }

  /** The mature crops the player's Harvest Moon sweep reaches from {@code target}, target first. */
  static List<Watched> replantReach(PlayerRef player, BlockRef target) {
    List<Watched> crops = new ArrayList<>();
    crops.add(new Watched(target, target.type()));
    double radius = HerbalismParts.sweepRadius(player);
    if (radius <= 0D) {
      return crops;
    }
    HerbalismField.scan(target.world(), target.location(), radius, SWEEP_SCAN_BUDGET, (BlockRef block) -> {
      if (HerbalismHarvest.isMature(block) && !block.pos().equals(target.pos())) {
        crops.add(new Watched(block, block.type()));
      }
    });
    return crops;
  }

  /** After {@code delayTicks}, hands {@code then} the watched crops that were harvested and replanted at age 0. */
  static void afterReplant(PlayerRef player, List<Watched> crops, long delayTicks, Consumer<List<BlockRef>> then) {
    AdaptApi.scheduler().runEntity(player, () -> {
      List<BlockRef> replanted = new ArrayList<>(crops.size());
      for (Watched crop : crops) {
        BlockRef block = crop.block();
        if (block.type().equals(crop.type()) && block.state().age() == 0) {
          replanted.add(block);
        }
      }
      if (!replanted.isEmpty()) {
        then.accept(replanted);
      }
    }, delayTicks);
  }
}

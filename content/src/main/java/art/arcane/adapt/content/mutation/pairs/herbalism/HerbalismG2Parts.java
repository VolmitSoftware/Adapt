package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Reading which crops a harvest took and replanted, for the abilities that act on its harvests. */
final class HerbalismG2Parts {
  /** Ticks after the click by which Compost Cascade has harvested and replanted. */
  static final long REPLANT_SETTLE_TICKS = 2L;

  private HerbalismG2Parts() {
  }

  /** A mature crop seen before a harvest, and the type it was. */
  record Watched(BlockRef block, Id type) {
  }

  /** Whether the sweep that took {@code picks} replanted {@code crop} from seed. */
  static boolean replanted(List<HarvestMoon.Pick> picks, BlockRef crop) {
    for (HarvestMoon.Pick pick : picks) {
      if (pick.replanted() && pick.crop().pos().equals(crop.pos())) {
        return true;
      }
    }
    return false;
  }

  /** The crops of {@code picks} the sweep replanted from seed that were not farmed. */
  static List<BlockRef> naturalReplants(List<HarvestMoon.Pick> picks) {
    List<BlockRef> crops = new ArrayList<>(picks.size());
    for (HarvestMoon.Pick pick : picks) {
      if (pick.replanted() && !pick.farmed()) {
        crops.add(pick.crop());
      }
    }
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

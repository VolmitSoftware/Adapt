package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/** Reading which crops a harvest took and replanted, for the abilities that act on its harvests. */
final class HerbalismG2Parts {
  private HerbalismG2Parts() {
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
}

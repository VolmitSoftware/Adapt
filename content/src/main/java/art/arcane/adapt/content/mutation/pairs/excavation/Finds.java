package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.adaptation.excavation.ExcavationLoot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Extra finds the Excavation abilities roll on shovel digs. Inside a mutation Treasure Hunter, Grave Digger and Mudlark
 * are fused into Gravekeeper, so each ability rolls its own find and drops it with Treasure Hunter's sparkle.
 */
final class Finds {
  private Finds() {
  }

  /** A player's own shovel dig of one of {@code blocks} that rolls under {@code chance}. */
  static boolean rolls(BlockBreakEvent e, double chance, String... blocks) {
    return Digging.shovelDig(e) && Digging.is(e.block().type(), blocks)
        && ThreadLocalRandom.current().nextDouble() < chance;
  }

  /** Drops {@code amount} of {@code item} at {@code at} as a find; {@code rare} adds the brighter sparkle. */
  static void drop(Adaptation<?> owner, PlayerRef player, Loc at, Id item, int amount, boolean rare) {
    ExcavationFinds.unearthTreasure(owner, player, at, new ExcavationLoot.Roll(item, amount, rare ? 1D : 30D));
  }

  /** One of {@code items} at random. */
  static Id pick(List<String> items) {
    return Id.minecraft(items.get(ThreadLocalRandom.current().nextInt(items.size())));
  }
}

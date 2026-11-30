package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Stealth leading Architect, third ability: Ghost's Armor refills faster while you stand under a roof you built: the
 * first block over your head is one a player placed.
 */
public final class SafeHouse extends GhostRefill<SafeHouse.Config> {
  public SafeHouse(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_door"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(1D + share(level), 1) + "x", 1);
    statLore(v, getConfig().roofReach, 2);
  }

  @Override
  protected boolean sheltered(PlayerRef player) {
    BlockRef above = player.world().blockAt(player.location()).relative(0, 2, 0);
    for (int step = 0; step < getConfig().roofReach; step++) {
      if (!above.isAir()) {
        return Mutations.farmed(above);
      }
      above = above.relative(0, 1, 0);
    }
    return false;
  }

  @Override
  protected double share(int level) {
    return byLevel(getConfig().refillByLevel, level) - 1D;
  }

  @ConfigDescription("Ghost's Armor refills faster under a roof you built.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ghost's Armor refill under your roof at levels 1, 2 and 3, as a multiple of its usual rate.", impact = "Higher values rebuild the layer sooner.")
    double[] refillByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Blocks over your head searched for the roof.", impact = "Higher values count taller rooms.")
    int roofReach = 6;
  }
}

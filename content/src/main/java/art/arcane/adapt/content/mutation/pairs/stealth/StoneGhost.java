package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Stealth leading Discovery, third ability: Ghost's Armor refills faster underground, as World Armor reads the stone
 * around you: hard stone underfoot, and the sky out of reach or a stone ceiling close over your head.
 */
public final class StoneGhost extends GhostRefill<StoneGhost.Config> {
  public StoneGhost(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("deepslate"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(share(level), 0), 1);
  }

  @Override
  protected boolean sheltered(PlayerRef player) {
    BlockRef feet = player.world().blockAt(player.location());
    if (!stone(feet.relative(0, -1, 0))) {
      return false;
    }
    if (feet.skyLight() == 0) {
      return true;
    }
    BlockRef above = feet.relative(0, 2, 0);
    for (int step = 0; step < getConfig().ceilingReach; step++) {
      if (!above.isAir()) {
        return stone(above);
      }
      above = above.relative(0, 1, 0);
    }
    return false;
  }

  private boolean stone(BlockRef block) {
    return block.isSolid() && block.hardness() >= getConfig().stoneHardness;
  }

  @Override
  protected double share(int level) {
    return byLevel(getConfig().fasterByLevel, level);
  }

  @ConfigDescription("Ghost's Armor refills faster underground.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much faster Ghost's Armor refills underground at levels 1, 2 and 3.", impact = "Higher values rebuild the layer sooner.")
    double[] fasterByLevel = {0.35D, 0.5D, 0.75D};
    @ConfigDoc(value = "Least hardness of the block underfoot that counts as stone.", impact = "Lower values let dirt and gravel count.")
    double stoneHardness = 1.5D;
    @ConfigDoc(value = "Blocks over your head searched for a stone ceiling.", impact = "Higher values count taller caves.")
    int ceilingReach = 4;
  }
}

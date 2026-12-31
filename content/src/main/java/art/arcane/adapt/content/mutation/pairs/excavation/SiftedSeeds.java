package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;

/**
 * Excavation leading Herbalism, second ability: breaking grass blocks and dirt with a shovel rolls a share of
 * Herbalist's Luck, the way breaking grass does, turning up seeds and saplings.
 */
public final class SiftedSeeds extends PairAbility<SiftedSeeds.Config> {
  public SiftedSeeds(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wheat_seeds"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    int level = getActiveLevel(e.player());
    if (level > 0 && Finds.rolls(e, getConfig().luckChance * byLevel(getConfig().shareByLevel, level), "grass_block",
        "dirt", "coarse_dirt", "rooted_dirt", "podzol")) {
      fire(e.player(), null, e.block().center(), Mutations.farmed(e.block()), e.block().center());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = context(Loc.class);
    if (at == null || getConfig().finds.isEmpty()) {
      return Outcome.MISSED;
    }
    Finds.drop(this, use.player(), at, Finds.pick(getConfig().finds), 1, false);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Shovel digs of grass and dirt roll a share of Herbalist's Luck.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Herbalist's Luck chance a dig rolls against, before the level share.", impact = "Higher values find more.")
    double luckChance = 0.1D;
    @ConfigDoc(value = "Share of that chance at levels 1, 2 and 3.", impact = "Higher values find more.")
    double[] shareByLevel = {0.75D, 1D, 1.5D};
    @ConfigDoc(value = "Seeds and saplings a find can be.", impact = "Changes what turns up.")
    List<String> finds = new ArrayList<>(List.of("wheat_seeds", "beetroot_seeds", "pumpkin_seeds", "melon_seeds",
        "oak_sapling", "birch_sapling"));
  }
}

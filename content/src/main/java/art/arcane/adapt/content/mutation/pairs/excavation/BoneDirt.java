package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Excavation leading TragOul, third ability: digging dirt, soul sand and soul soil with a shovel turns up old bones,
 * feed for Marrow Armor and your Skeletal Servants.
 */
public final class BoneDirt extends PairAbility<BoneDirt.Config> {
  private static final Id BONE = Id.minecraft("bone");

  public BoneDirt(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().bonesByLevel, level), 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    int level = getActiveLevel(e.player());
    if (level <= 0 || !Digging.shovelDig(e)
        || !Digging.is(e.block().type(), "dirt", "coarse_dirt", "rooted_dirt", "soul_sand", "soul_soil")
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, level)) {
      return;
    }
    fire(e.player(), null, e.block().center(), Mutations.farmed(e.block()), e.block().center());
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = context(Loc.class);
    if (at == null) {
      return Outcome.MISSED;
    }
    ExcavationFinds.surface(use.player(), at,
        AdaptApi.platform().host().items().create(BONE, byLevel(getConfig().bonesByLevel, use.level())), null);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Digging dirt, soul sand and soul soil with a shovel turns up bones.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a dig turns up bones at levels 1, 2 and 3.", impact = "Higher values find bones more often.")
    double[] chanceByLevel = {0.15D, 0.25D, 0.4D};
    @ConfigDoc(value = "Bones per find at levels 1, 2 and 3.", impact = "Higher values find more at once.")
    int[] bonesByLevel = {1, 1, 2};
  }
}

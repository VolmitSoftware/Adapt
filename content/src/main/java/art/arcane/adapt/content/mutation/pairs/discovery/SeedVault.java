package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBrushEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Discovery leading Herbalism, second ability: a finished suspicious block can turn up an old seed: torchflower seeds,
 * a pitcher pod, or rarely a sniffer egg.
 */
public final class SeedVault extends PairAbility<SeedVault.Config> {
  public SeedVault(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("torchflower_seeds"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(chance(level), 0), 1);
    statLore(v, Format.pc(chance(level) * getConfig().eggShare, 1), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBrushEvent e) {
    if (PairFinds.finishesBrush(e) && getActiveLevel(e.player()) > 0) {
      fire(e.player(), null, e.block().center(), Mutations.farmed(e.block()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ThreadLocalRandom random = ThreadLocalRandom.current();
    double roll = random.nextDouble();
    double chance = chance(use.level());
    if (roll >= chance) {
      return Outcome.MISSED;
    }
    String seed = roll < chance * getConfig().eggShare ? "sniffer_egg" : random.nextBoolean() ? "torchflower_seeds" : "pitcher_pod";
    PairFinds.give(use.player(), PairFinds.item(seed, 1), use.center());
    cue(use.center(), new FxCue(Id.adapt("discovery/brushed_find"), FxArgs.EMPTY), FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.HAPPY_VILLAGER, 10, 0.4D));
    return Outcome.INSTANT;
  }

  double chance(int level) {
    return Math.max(0D, Math.min(1D, byLevel(getConfig().chanceByLevel, level)));
  }

  @ConfigDescription("A finished suspicious block can turn up an old seed or, rarely, a sniffer egg.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of a seed per finished block at levels 1, 2 and 3.", impact = "Higher values turn up seeds more often.")
    double[] chanceByLevel = {0.05D, 0.08D, 0.12D};
    @ConfigDoc(value = "Share of the seed chance that turns up a sniffer egg instead.", impact = "Higher values give more eggs.")
    double eggShare = 0.2D;
  }
}

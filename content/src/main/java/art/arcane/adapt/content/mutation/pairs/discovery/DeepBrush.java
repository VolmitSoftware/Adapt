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
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.adaptation.excavation.ExcavationLoot;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Gravekeeper;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBrushEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.concurrent.ThreadLocalRandom;

/** Discovery leading Excavation, second ability: a finished suspicious block also rolls Treasure Hunter's loot table. */
public final class DeepBrush extends PairAbility<DeepBrush.Config> {
  private final ExcavationLoot loot = new ExcavationLoot();

  public DeepBrush(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_shovel"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, rolls(level), 1);
    statLore(v, Format.pc(share(level), 0), 2);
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
    PlayerRef player = use.player();
    ThreadLocalRandom random = ThreadLocalRandom.current();
    double chance = treasureChance(player) * share(use.level());
    int found = 0;
    for (int roll = 0; roll < rolls(use.level()); roll++) {
      if (random.nextDouble() >= chance) {
        continue;
      }
      ExcavationLoot.Roll drawn = loot.roll(ExcavationFinds.TREASURE_TABLE, random);
      if (drawn != null) {
        PairFinds.give(player, PairFinds.item(drawn.material().path(), drawn.amount()), use.center());
        found++;
      }
    }
    if (found <= 0) {
      return Outcome.MISSED;
    }
    cue(use.center(), new FxCue(Id.adapt("discovery/brushed_find"), FxArgs.EMPTY), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.WAX_ON, 8, 0.4D));
    return Outcome.INSTANT;
  }

  /** Gravekeeper's treasure chance at the player's level, which stands in for Treasure Hunter; else the config's. */
  double treasureChance(PlayerRef player) {
    Gravekeeper gravekeeper = PairAbility.owned(Gravekeeper.ID, Gravekeeper.class);
    int level = gravekeeper == null ? 0 : gravekeeper.getActiveLevel(player);
    return level > 0 ? gravekeeper.getTreasureChance(level) : getConfig().treasureChance;
  }

  int rolls(int level) {
    return Math.max(0, byLevel(getConfig().rollsByLevel, level));
  }

  double share(int level) {
    return Math.max(0D, byLevel(getConfig().chanceShareByLevel, level));
  }

  @ConfigDescription("A finished suspicious block also rolls Treasure Hunter's loot table.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Treasure rolls at levels 1, 2 and 3.", impact = "Higher values roll more treasure per block.")
    int[] rollsByLevel = {1, 1, 2};
    @ConfigDoc(value = "Share of the treasure chance each roll gets at levels 1, 2 and 3.", impact = "Higher values make the rolls land more often.")
    double[] chanceShareByLevel = {0.5D, 1D, 1D};
    @ConfigDoc(value = "Treasure chance used when you have not learned Gravekeeper.", impact = "Higher values make the rolls likelier.")
    double treasureChance = 0.2D;
  }
}

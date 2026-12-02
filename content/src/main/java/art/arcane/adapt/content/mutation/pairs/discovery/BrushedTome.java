package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBrushEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/** Discovery leading Enchanting, second ability: a finished suspicious block can turn up an enchanted book. */
public final class BrushedTome extends PairAbility<BrushedTome.Config> {
  public BrushedTome(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chiseled_bookshelf"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(chance(level), 0), 1);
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
    Random random = ThreadLocalRandom.current();
    if (random.nextDouble() >= chance(use.level())) {
      return Outcome.MISSED;
    }
    int levels = getConfig().minEnchantLevels + random.nextInt(Math.max(1, getConfig().maxEnchantLevels - getConfig().minEnchantLevels + 1));
    ItemRef book = AdaptApi.platform().host().items().enchantWithLevels(PairFinds.item("book", 1), levels, false, random);
    PlayerRef player = use.player();
    PairFinds.give(player, book, use.center());
    cue(use.center(), new FxCue(Id.adapt("discovery/brushed_find"), FxArgs.builder().flag("tome", true).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.ENCHANT, 16, 0.5D));
    return Outcome.INSTANT;
  }

  double chance(int level) {
    return Math.max(0D, byLevel(getConfig().chanceByLevel, level));
  }

  @ConfigDescription("A finished suspicious block can turn up an enchanted book.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of a book per finished block at levels 1, 2 and 3.", impact = "Higher values turn up books more often.")
    double[] chanceByLevel = {0.02D, 0.04D, 0.06D};
    @ConfigDoc(value = "Fewest enchanting levels the book is made with.", impact = "Higher values make weak books rarer.")
    int minEnchantLevels = 5;
    @ConfigDoc(value = "Most enchanting levels the book is made with.", impact = "Higher values allow stronger books.")
    int maxEnchantLevels = 20;
  }
}

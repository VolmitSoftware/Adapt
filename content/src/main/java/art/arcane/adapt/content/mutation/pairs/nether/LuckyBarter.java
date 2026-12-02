package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Nether leading Hunter, second ability: a credited piglin barter can add one more of an item it paid. */
public final class LuckyBarter extends BarterAbility<LuckyBarter.Config> {
  public LuckyBarter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_foot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  protected int toss() {
    return 3;
  }

  @Override
  protected double chance(PlayerRef broker, int level) {
    return byLevel(getConfig().chanceByLevel, level);
  }

  @Override
  protected boolean pay(PlayerRef broker, List<ItemRef> outcome, int level) {
    ItemRef extra = outcome.get(ThreadLocalRandom.current().nextInt(outcome.size())).copy();
    if (extra.isEmpty()) {
      return false;
    }
    outcome.add(extra);
    return true;
  }

  @ConfigDescription("Piglin barters credited to you can pay one extra item.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a credited barter adds one more of an item it paid, at levels 1, 2 and 3.", impact = "Higher values add extra items more often.")
    double[] chanceByLevel = {0.10D, 0.20D, 0.30D};
  }
}

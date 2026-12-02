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

import java.util.ArrayList;
import java.util.List;

/** Nether leading Crafting, second ability: a credited piglin barter can pay its whole payout twice. */
public final class DoubleBarter extends BarterAbility<DoubleBarter.Config> {
  public DoubleBarter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gold_ingot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  protected int toss() {
    return 2;
  }

  @Override
  protected double chance(PlayerRef broker, int level) {
    return byLevel(getConfig().chanceByLevel, level);
  }

  @Override
  protected boolean pay(PlayerRef broker, List<ItemRef> outcome, int level) {
    List<ItemRef> second = new ArrayList<>(outcome.size());
    for (ItemRef item : outcome) {
      if (item != null && !item.isEmpty()) {
        second.add(item.copy());
      }
    }
    outcome.addAll(second);
    return !second.isEmpty();
  }

  @ConfigDescription("Piglin barters credited to you can pay out twice.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a credited barter pays its items a second time, at levels 1, 2 and 3.", impact = "Higher values double barters more often.")
    double[] chanceByLevel = {0.10D, 0.20D, 0.30D};
  }
}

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

/** Nether leading Brewing, third ability: a credited piglin barter can add a brewing ingredient. */
public final class PiglinApothecary extends BarterAbility<PiglinApothecary.Config> {
  static final List<Id> INGREDIENTS = List.of(Id.minecraft("ghast_tear"), Id.minecraft("magma_cream"),
      Id.minecraft("blaze_powder"));

  public PiglinApothecary(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  protected int toss() {
    return 4;
  }

  @Override
  protected double chance(PlayerRef broker, int level) {
    return byLevel(getConfig().chanceByLevel, level);
  }

  @Override
  protected boolean pay(PlayerRef broker, List<ItemRef> outcome, int level) {
    outcome.add(NetherKit.item(INGREDIENTS.get(ThreadLocalRandom.current().nextInt(INGREDIENTS.size())), 1));
    return true;
  }

  @ConfigDescription("Piglin barters credited to you can add a ghast tear, magma cream or blaze powder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a credited barter adds a brewing ingredient, at levels 1, 2 and 3.", impact = "Higher values add ingredients more often.")
    double[] chanceByLevel = {0.05D, 0.10D, 0.15D};
  }
}

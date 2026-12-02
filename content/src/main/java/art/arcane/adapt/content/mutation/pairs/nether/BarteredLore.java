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

/** Nether leading Enchanting, third ability: a credited piglin barter can add a Soul Speed or Fire Protection book. */
public final class BarteredLore extends BarterAbility<BarteredLore.Config> {
  static final Id ENCHANTED_BOOK = Id.minecraft("enchanted_book");
  static final Id SOUL_SPEED = Id.minecraft("soul_speed");
  static final Id FIRE_PROTECTION = Id.minecraft("fire_protection");

  public BarteredLore(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("book"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  protected int toss() {
    return 0;
  }

  @Override
  protected double chance(PlayerRef broker, int level) {
    return byLevel(getConfig().chanceByLevel, level);
  }

  @Override
  protected boolean pay(PlayerRef broker, List<ItemRef> outcome, int level) {
    ThreadLocalRandom random = ThreadLocalRandom.current();
    boolean soulSpeed = random.nextBoolean();
    ItemRef book = NetherKit.item(ENCHANTED_BOOK, 1);
    book.setStoredEnchantment(soulSpeed ? SOUL_SPEED : FIRE_PROTECTION, 1 + random.nextInt(soulSpeed ? 3 : 4));
    outcome.add(book);
    return true;
  }

  @ConfigDescription("Piglin barters credited to you can add a Soul Speed or Fire Protection book.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a credited barter adds an enchanted book, at levels 1, 2 and 3.", impact = "Higher values add books more often.")
    double[] chanceByLevel = {0.03D, 0.05D, 0.08D};
  }
}

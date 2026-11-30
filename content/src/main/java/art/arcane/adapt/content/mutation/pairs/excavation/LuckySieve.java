package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.adaptation.excavation.ExcavationLoot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Excavation leading Brewing, third ability: with a potion on you, digging soft ground rolls Treasure Hunter's finds
 * more often, and a rare roll can turn up glowstone, nether wart or blaze powder. Any potion counts; brewed potions
 * carry no owner stamp the dig could read.
 */
public final class LuckySieve extends PairAbility<LuckySieve.Config> {
  private final ExcavationLoot loot = new ExcavationLoot();

  public LuckySieve(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glowstone_dust"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().chanceMultiplierByLevel, level), 2), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || !carriesPotion(player)) {
      return;
    }
    double chance = getConfig().treasureChance * byLevel(getConfig().chanceMultiplierByLevel, level);
    if (Finds.rolls(e, chance, "sand", "red_sand", "gravel", "mud", "clay")) {
      fire(player, null, e.block().center(), Mutations.farmed(e.block()), e.block().center());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = context(Loc.class);
    if (at == null) {
      return Outcome.MISSED;
    }
    ThreadLocalRandom random = ThreadLocalRandom.current();
    if (random.nextDouble() < getConfig().brewingShare) {
      Finds.drop(this, use.player(), at, Finds.pick(getConfig().brewingFinds), 1, true);
      return Outcome.INSTANT;
    }
    ExcavationLoot.Roll roll = loot.roll(getConfig().lootTable, random);
    if (roll == null) {
      return Outcome.MISSED;
    }
    ExcavationFinds.unearthTreasure(this, use.player(), at, roll);
    return Outcome.INSTANT;
  }

  private static boolean carriesPotion(PlayerRef player) {
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && !item.isEmpty() && Digging.is(item.type(), "potion", "splash_potion", "lingering_potion")) {
        return true;
      }
    }
    ItemRef off = player.inventory().offHand();
    return off != null && Digging.is(off.type(), "potion", "splash_potion", "lingering_potion");
  }

  @ConfigDescription("With a potion on you, soft ground digs roll treasure more often, with brewing finds among them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Base chance a loose soft-ground dig rolls a find, before the level multiplier.", impact = "Higher values find more.")
    double treasureChance = 0.05D;
    @ConfigDoc(value = "Find chance multiplier at levels 1, 2 and 3.", impact = "Higher values find more often.")
    double[] chanceMultiplierByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Share of finds that are a brewing ingredient instead of treasure.", impact = "Higher values turn up more glowstone, wart and blaze powder.")
    double brewingShare = 0.2D;
    @ConfigDoc(value = "Brewing ingredients a find can be.", impact = "Changes what the brewing finds are.")
    List<String> brewingFinds = new ArrayList<>(List.of("glowstone_dust", "nether_wart", "blaze_powder"));
    @ConfigDoc(value = "Weighted treasure formatted as MATERIAL:weight:min:max.", impact = "Changes what treasure finds are.")
    List<String> lootTable = new ArrayList<>(ExcavationFinds.TREASURE_TABLE);
  }
}

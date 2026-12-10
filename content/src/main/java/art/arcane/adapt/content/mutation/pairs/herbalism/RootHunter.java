package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.adaptation.excavation.ExcavationLoot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationTreasureHunter;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Herbalism leading Excavation, first ability: potatoes, carrots and beetroots taken with Harvest Moon roll Treasure
 * Hunter's loot from the soil underneath, without breaking the farmland.
 */
public final class RootHunter extends PairAbility<RootHunter.Config> implements HarvestMoon.PickHook {
  private static final Set<Id> ROOTS = Set.of(Id.minecraft("potatoes"), Id.minecraft("carrots"), Id.minecraft("beetroots"));
  private final ExcavationLoot loot = new ExcavationLoot();

  public RootHunter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potato"));
    requires(HarvestMoon.ID, ExcavationTreasureHunter.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void picked(PlayerRef player, BlockRef target, boolean farmed, List<HarvestMoon.Pick> picks) {
    if (getActiveLevel(player) <= 0 || HerbalismParts.level(ExcavationTreasureHunter.ID, player) <= 0) {
      return;
    }
    List<BlockRef> taken = new ArrayList<>();
    for (HarvestMoon.Pick pick : picks) {
      if (ROOTS.contains(pick.type()) && !pick.farmed()) {
        taken.add(pick.crop());
      }
    }
    if (!taken.isEmpty()) {
      fire(player, null, target.center(), false, new Taken(taken));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Taken taken = context(Taken.class);
    PlayerRef player = use.player();
    ExcavationTreasureHunter hunter = PairAbility.owned(ExcavationTreasureHunter.ID, ExcavationTreasureHunter.class);
    int hunterLevel = HerbalismParts.level(ExcavationTreasureHunter.ID, player);
    if (taken == null || hunter == null || hunterLevel <= 0) {
      return Outcome.MISSED;
    }
    double chance = hunter.getTreasureChance(hunterLevel) * byLevel(getConfig().shareByLevel, use.level());
    ThreadLocalRandom random = ThreadLocalRandom.current();
    int found = 0;
    for (BlockRef root : taken.roots()) {
      if (found >= getConfig().maxFindsPerSweep || random.nextDouble() >= chance) {
        continue;
      }
      ExcavationLoot.Roll roll = loot.roll(ExcavationFinds.TREASURE_TABLE, random);
      if (roll != null) {
        ExcavationFinds.unearthTreasure(this, player, root.center(), roll);
        found++;
      }
    }
    return found > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private record Taken(List<BlockRef> roots) {
  }

  @ConfigDescription("Root crops taken with Harvest Moon roll Treasure Hunter's loot from the soil underneath.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Treasure Hunter's chance each root crop rolls with at levels 1, 2 and 3, from 0 to 1.", impact = "Higher values unearth more treasure.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Most treasures one sweep unearths.", impact = "Lower values keep big fields from paying out too much at once.")
    int maxFindsPerSweep = 4;
  }
}

package art.arcane.adapt.content.mutation.pairs.herbalism;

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
import art.arcane.adapt.content.adaptation.excavation.ExcavationLoot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationTreasureHunter;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismField;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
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
public final class RootHunter extends PairAbility<RootHunter.Config> {
  private static final Set<Id> ROOTS = Set.of(Id.minecraft("potatoes"), Id.minecraft("carrots"), Id.minecraft("beetroots"));
  private static final int SWEEP_SCAN_BUDGET = 8192;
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

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef target = HerbalismParts.replantTarget(e);
    if (target == null || HerbalismParts.level(ExcavationTreasureHunter.ID, player) <= 0) {
      return;
    }
    List<BlockRef> roots = new ArrayList<>();
    HerbalismField.scan(target.world(), target.location(), Math.max(0.5D, HerbalismParts.sweepRadius(player)),
        SWEEP_SCAN_BUDGET, (BlockRef crop) -> {
          if (ROOTS.contains(crop.type()) && HerbalismHarvest.isMature(crop) && !Mutations.farmedHarvest(crop)) {
            roots.add(crop);
          }
        });
    if (roots.isEmpty()) {
      return;
    }
    List<Id> types = new ArrayList<>(roots.size());
    for (BlockRef root : roots) {
      types.add(root.type());
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      List<BlockRef> taken = new ArrayList<>();
      for (int i = 0; i < roots.size(); i++) {
        BlockRef root = roots.get(i);
        if (!root.type().equals(types.get(i)) || !HerbalismHarvest.isMature(root)) {
          taken.add(root);
        }
      }
      if (!taken.isEmpty()) {
        fire(player, null, target.center(), false, new Taken(taken));
      }
    }, 2L);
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

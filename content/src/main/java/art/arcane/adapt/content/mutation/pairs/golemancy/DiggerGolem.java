package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.adaptation.excavation.ExcavationLoot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.adaptation.excavation.ExcavationTreasureHunter;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Golemancy leading Excavation, first ability: a Breaker golem with a shovel in its home chest digs the soft ground
 * around each block it breaks, as Tunneler spreads, and rolls Treasure Hunter finds on sand and gravel.
 */
public final class DiggerGolem extends PairAbility<DiggerGolem.Config> {
  private static final Set<Id> TREASURE_GROUND = Set.of(Id.minecraft("sand"), Id.minecraft("red_sand"), Id.minecraft("gravel"));
  private final ExcavationLoot loot = new ExcavationLoot();

  public DiggerGolem(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_shovel"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().spreadByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().treasureShareByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(GolemTaskDoneEvent e) {
    if (GolemWork.BREAK.equals(e.task().type()) && Golems.runs(e.golem(), GolemCoreType.BREAKER) && getActiveLevel(e.owner()) > 0) {
      BlockRef center = GolemWork.target(e.golem(), e.task());
      if (center != null) {
        fire(e.owner(), null, center.center(), Mutations.farmed(center), e.golem());
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    PlayerRef owner = use.player();
    ItemRef shovel = golem == null ? null : GolemWork.chestTool(golem, ItemKinds::isShovel);
    WorldRef world = golem == null ? null : golem.entity().world();
    if (shovel == null || world == null) {
      return Outcome.MISSED;
    }
    int spread = byLevel(getConfig().spreadByLevel, use.level());
    ExcavationTreasureHunter hunter = PairAbility.owned(ExcavationTreasureHunter.ID, ExcavationTreasureHunter.class);
    int hunterLevel = Golems.level(hunter, owner);
    double treasure = hunterLevel <= 0 ? 0D : hunter.getTreasureChance(hunterLevel) * byLevel(getConfig().treasureShareByLevel, use.level());
    int cx = use.center().blockX();
    int cy = use.center().blockY();
    int cz = use.center().blockZ();
    if (waveDig(golem, owner, world, shovel, spread, treasure, cx, cy, cz)) {
      return Outcome.INSTANT;
    }
    List<ItemRef> haul = new ArrayList<>();
    int dug = 0;
    for (int radius = 1; radius <= 2 && dug < spread; radius++) {
      for (int dx = -radius; dx <= radius && dug < spread; dx++) {
        for (int dz = -radius; dz <= radius && dug < spread; dz++) {
          if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) {
            continue;
          }
          BlockRef block = world.blockAt(cx + dx, cy, cz + dz);
          Id type = block.type();
          if (!ExcavationSoftFall.isSoftGround(type)) {
            continue;
          }
          List<ItemRef> drops = GolemWork.breakFor(this, owner, block, shovel);
          if (drops.isEmpty()) {
            continue;
          }
          dug++;
          haul.addAll(drops);
          if (TREASURE_GROUND.contains(type) && ThreadLocalRandom.current().nextDouble() < treasure) {
            ExcavationLoot.Roll roll = loot.roll(ExcavationFinds.TREASURE_TABLE, ThreadLocalRandom.current());
            if (roll != null) {
              haul.add(AdaptApi.platform().host().items().create(roll.material(), roll.amount()));
            }
          }
        }
      }
    }
    if (dug == 0) {
      return Outcome.MISSED;
    }
    GolemWork.deliver(golem, haul);
    return Outcome.INSTANT;
  }

  /** The same dig as a wave rolling outward from the first block, where the platform draws one. */
  private boolean waveDig(GolemHandle golem, PlayerRef owner, WorldRef world, ItemRef shovel, int spread, double treasure,
                          int cx, int cy, int cz) {
    List<BlockRef> ring = new ArrayList<>();
    for (int radius = 1; radius <= 2 && ring.size() < spread; radius++) {
      for (int dx = -radius; dx <= radius && ring.size() < spread; dx++) {
        for (int dz = -radius; dz <= radius && ring.size() < spread; dz++) {
          BlockRef block = world.blockAt(cx + dx, cy, cz + dz);
          if (Math.max(Math.abs(dx), Math.abs(dz)) == radius && ExcavationSoftFall.isSoftGround(block.type())) {
            ring.add(block);
          }
        }
      }
    }
    return !ring.isEmpty() && GolemWork.breakWave(this, owner, ring, (BlockRef block) -> {
      Id type = block.type();
      List<ItemRef> drops = new ArrayList<>(GolemWork.breakFor(this, owner, block, shovel));
      if (!drops.isEmpty() && TREASURE_GROUND.contains(type) && ThreadLocalRandom.current().nextDouble() < treasure) {
        ExcavationLoot.Roll roll = loot.roll(ExcavationFinds.TREASURE_TABLE, ThreadLocalRandom.current());
        if (roll != null) {
          drops.add(AdaptApi.platform().host().items().create(roll.material(), roll.amount()));
        }
      }
      return drops;
    }, (List<ItemRef> haul) -> GolemWork.deliver(golem, haul));
  }

  @ConfigDescription("Breaker golems with a shovel at home dig the soft ground around each break and find treasure in sand and gravel.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Soft blocks dug around each break at levels 1, 2 and 3.", impact = "Higher values clear soft ground faster.")
    int[] spreadByLevel = {3, 5, 9};
    @ConfigDoc(value = "Share of your Treasure Hunter chance the golem rolls at levels 1, 2 and 3.", impact = "Higher values find more treasure.")
    double[] treasureShareByLevel = {0.5D, 0.75D, 1D};
  }
}

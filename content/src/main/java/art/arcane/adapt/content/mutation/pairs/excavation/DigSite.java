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
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Excavation leading Discovery, first ability: dirt, sand and gravel dug near a structure can roll archaeology
 * rewards, sherds included, as if they were suspicious blocks.
 */
public final class DigSite extends PairAbility<DigSite.Config> {
  private final ExcavationLoot loot = new ExcavationLoot();

  public DigSite(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brush"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    int level = getActiveLevel(e.player());
    if (level <= 0) {
      return;
    }
    double chance = getConfig().suspiciousChance * byLevel(getConfig().shareByLevel, level);
    if (Finds.rolls(e, chance, "dirt", "coarse_dirt", "grass_block", "sand", "red_sand", "gravel")
        && nearStructure(e.block(), byLevel(getConfig().reachByLevel, level))) {
      fire(e.player(), null, e.block().center(), Mutations.farmed(e.block()), e.block().center());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = context(Loc.class);
    ExcavationLoot.Roll roll = at == null ? null : loot.roll(getConfig().lootTable, ThreadLocalRandom.current());
    if (roll == null) {
      return Outcome.MISSED;
    }
    ExcavationFinds.unearthTreasure(this, use.player(), at, roll);
    return Outcome.INSTANT;
  }

  /** Whether a generated structure's bounds come within {@code reach} of the block, in the chunks around it. */
  static boolean nearStructure(BlockRef block, double reach) {
    WorldRef world = block.world();
    int radius = (int) Math.ceil(reach / 16D);
    int cx = Math.floorDiv(block.x(), 16);
    int cz = Math.floorDiv(block.z(), 16);
    for (int dx = -radius; dx <= radius; dx++) {
      for (int dz = -radius; dz <= radius; dz++) {
        if (!world.isChunkLoaded(cx + dx, cz + dz)) {
          continue;
        }
        for (GeneratedStructure structure : world.structuresAt(cx + dx, cz + dz)) {
          if (structure.bounds().expand(reach).contains(block.center().position())) {
            return true;
          }
        }
      }
    }
    return false;
  }

  @ConfigDescription("Soft ground dug near a structure can roll archaeology rewards.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from a structure a dig still counts at levels 1, 2 and 3.", impact = "Higher values work farther out.")
    double[] reachByLevel = {8D, 16D, 32D};
    @ConfigDoc(value = "Chance a suspicious block would turn up a reward, before the level share.", impact = "Higher values find more.")
    double suspiciousChance = 0.25D;
    @ConfigDoc(value = "Share of that chance a dig gets at levels 1, 2 and 3.", impact = "Higher values find more.")
    double[] shareByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Weighted rewards formatted as MATERIAL:weight:min:max.", impact = "Changes what a dig site turns up.")
    List<String> lootTable = new ArrayList<>(ExcavationFinds.TREASURE_TABLE);
  }
}

package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArchaeologist;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Golemancy leading Discovery, second ability: a Breaker golem with a brush in its home chest works the suspicious sand
 * and gravel near it, rolling your Archaeologist bonus once for each one it finds. The block is left for you to brush.
 */
public final class DigSiteGolem extends PairAbility<DigSiteGolem.Config> {
  private static final Set<Id> SUSPICIOUS = Set.of(Id.minecraft("suspicious_sand"), Id.minecraft("suspicious_gravel"));
  private static final Id BRUSH = Id.minecraft("brush");
  /** Worked sites of a chunk, kept in its data so each site pays once across restarts. */
  private static final DataKey<int[]> WORKED = DataKey.adapt("golemancy_dig_site_worked", DataCodecs.INT_ARRAY);
  private static final int MAX_WORKED_PER_CHUNK = 4096;

  public DigSiteGolem(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brush"));
    requires(DiscoveryArchaeologist.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(GolemTaskDoneEvent e) {
    if (GolemWork.BREAK.equals(e.task().type()) && Golems.runs(e.golem(), GolemCoreType.BREAKER) && getActiveLevel(e.owner()) > 0) {
      fire(e.owner(), null, e.at(), false, e.golem());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    DiscoveryArchaeologist archaeologist = PairAbility.owned(DiscoveryArchaeologist.ID, DiscoveryArchaeologist.class);
    int level = Golems.level(archaeologist, use.player());
    WorldRef world = golem == null ? null : golem.entity().world();
    if (world == null || level <= 0 || GolemWork.chestTool(golem, (ItemRef item) -> BRUSH.equals(item.type())) == null) {
      return Outcome.MISSED;
    }
    BlockRef site = site(world, golem.entity().location());
    if (site == null) {
      return Outcome.MISSED;
    }
    markWorked(site);
    ThreadLocalRandom random = ThreadLocalRandom.current();
    if (random.nextDouble() >= archaeologist.getBonusRollChance(level) * byLevel(getConfig().shareByLevel, use.level())) {
      return Outcome.MISSED;
    }
    ItemRef find = DiscoveryArchaeologist.rollReward(random.nextDouble() < archaeologist.getRareRewardChance(level));
    GolemWork.deliver(golem, List.of(find));
    return Outcome.INSTANT;
  }

  /** The nearest suspicious block around the golem it has not worked yet, or null. */
  private BlockRef site(WorldRef world, Loc at) {
    int r = getConfig().reach;
    for (int dy = -2; dy <= 2; dy++) {
      for (int dx = -r; dx <= r; dx++) {
        for (int dz = -r; dz <= r; dz++) {
          BlockRef block = world.blockAt(at.blockX() + dx, at.blockY() + dy, at.blockZ() + dz);
          if (SUSPICIOUS.contains(block.type()) && !worked(block)) {
            return block;
          }
        }
      }
    }
    return null;
  }

  private static boolean worked(BlockRef block) {
    int[] sites = block.world().chunkData(block.x() >> 4, block.z() >> 4).get(WORKED);
    if (sites == null) {
      return false;
    }
    int key = key(block);
    for (int site : sites) {
      if (site == key) {
        return true;
      }
    }
    return false;
  }

  private static void markWorked(BlockRef block) {
    DataHolder data = block.world().chunkData(block.x() >> 4, block.z() >> 4);
    int[] sites = data.get(WORKED);
    int[] next;
    if (sites == null) {
      next = new int[]{key(block)};
    } else if (sites.length >= MAX_WORKED_PER_CHUNK) {
      next = Arrays.copyOfRange(sites, 1, sites.length + 1);
      next[next.length - 1] = key(block);
    } else {
      next = Arrays.copyOf(sites, sites.length + 1);
      next[sites.length] = key(block);
    }
    data.set(WORKED, next);
  }

  /** The block's spot within its chunk. */
  private static int key(BlockRef block) {
    return ((block.y() - block.world().minHeight()) << 8) | ((block.z() & 15) << 4) | (block.x() & 15);
  }

  @ConfigDescription("Breaker golems with a brush at home roll your Archaeologist bonus on suspicious sand and gravel near them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your Archaeologist bonus chance the golem rolls at levels 1, 2 and 3.", impact = "Higher values find more.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Blocks around the golem searched for suspicious sand and gravel.", impact = "Higher values find more sites.")
    int reach = 4;
  }
}

package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Axes, first ability: a Harvest Moon sweep also shakes the trees in its reach; their leaves drop
 * apples, saplings and sticks into your inventory as leaf drops would, and the leaves stay up.
 */
public final class OrchardShake extends PairAbility<OrchardShake.Config> implements HarvestMoon.SweepHook {
  private static final int MAX_SEARCHED = 4096;
  private static final int CANOPY_REACH = 3;
  private final Map<TreeKey, Long> shaken = new ConcurrentHashMap<>();

  public OrchardShake(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("apple"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().treeCooldownMillisByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean takesProduce(PlayerRef p) {
    return false;
  }

  @Override
  public List<ItemRef> swept(PlayerRef p, BlockRef target, boolean farmed, List<ItemRef> produce) {
    if (getActiveLevel(p) > 0) {
      fire(p, null, target.center(), farmed, target);
    }
    return produce;
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef center = context(BlockRef.class);
    PlayerRef player = use.player();
    if (center == null) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    long cooldown = byLevel(getConfig().treeCooldownMillisByLevel, use.level());
    shaken.values().removeIf((Long at) -> now - at >= cooldown);
    ItemRef bareHand = AdaptApi.platform().host().items().empty();
    int trees = 0;
    for (BlockRef trunk : trunks(center, (int) Math.round(byLevel(getConfig().radiusByLevel, use.level())))) {
      TreeKey key = new TreeKey(trunk.world().uid().toString(), trunk.pos());
      if (trees >= getConfig().maxTrees || shaken.putIfAbsent(key, now) != null) {
        continue;
      }
      trees++;
      int leaves = 0;
      BlockRef crown = top(trunk);
      for (int x = -CANOPY_REACH; x <= CANOPY_REACH && leaves < getConfig().leavesPerTree; x++) {
        for (int y = -1; y <= CANOPY_REACH && leaves < getConfig().leavesPerTree; y++) {
          for (int z = -CANOPY_REACH; z <= CANOPY_REACH && leaves < getConfig().leavesPerTree; z++) {
            BlockRef leaf = crown.relative(x, y, z);
            if (!ItemKinds.isLeaves(leaf.type())) {
              continue;
            }
            leaves++;
            for (ItemRef drop : leaf.drops(bareHand, player)) {
              ExcavationFidelity.flyIn(drop, leaf.center(), player, null);
              for (ItemRef rest : player.inventory().addItem(drop)) {
                player.world().dropItem(player.location().position(), rest);
              }
            }
          }
        }
      }
      HerbalismFidelity.cue(this, crown.center(), "canopy_shake", FxArgs.EMPTY, FxPriority.AMBIENT, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx
              .particle(Particles.COMPOSTER, 8, 1D, 0.5D, 1D, 0D, 0.02D)
              .sound(Sounds.BLOCK_AZALEA_LEAVES_BREAK, 0.5F, 0.9F));
    }
    return trees > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** The lowest log of each trunk within {@code radius} of {@code center}, read from a bounded area. */
  private static List<BlockRef> trunks(BlockRef center, int radius) {
    List<BlockRef> trunks = new ArrayList<>();
    int searched = 0;
    for (int x = -radius; x <= radius && searched < MAX_SEARCHED; x++) {
      for (int z = -radius; z <= radius && searched < MAX_SEARCHED; z++) {
        for (int y = -2; y <= 4 && searched < MAX_SEARCHED; y++) {
          searched++;
          BlockRef block = center.relative(x, y, z);
          if (ItemKinds.isLog(block.type()) && !ItemKinds.isLog(block.relative(0, -1, 0).type())) {
            trunks.add(block);
          }
        }
      }
    }
    return trunks;
  }

  private static BlockRef top(BlockRef trunk) {
    BlockRef at = trunk;
    for (int i = 0; i < 32 && ItemKinds.isLog(at.relative(0, 1, 0).type()); i++) {
      at = at.relative(0, 1, 0);
    }
    return at;
  }

  private record TreeKey(String world, BlockPos base) {
  }

  @ConfigDescription("Harvest Moon sweeps shake the trees in reach for apples, saplings and sticks; the leaves stay up.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach around the sweep trees are shaken in at levels 1, 2 and 3, in blocks.", impact = "Higher values shake more of an orchard.")
    double[] radiusByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Time before one tree can be shaken again at levels 1, 2 and 3, in milliseconds.", impact = "Lower values let trees give more often.")
    long[] treeCooldownMillisByLevel = {600_000L, 420_000L, 300_000L};
    @ConfigDoc(value = "Leaves rolled for drops on each shaken tree.", impact = "Higher values give more per tree.")
    int leavesPerTree = 8;
    @ConfigDoc(value = "Most trees one sweep shakes.", impact = "Lower values keep each sweep's work small.")
    int maxTrees = 8;
  }
}

package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Excavation leading Axes, second ability: a Burrow shaft dug beside a tree trunk digs out its footing and the tree
 * comes down as Timberfall fells it. The logs go into your inventory and the stump stays in the pit.
 */
public final class UndercutTrunk extends PairAbility<UndercutTrunk.Config> {
  private static final List<BlockFace> SIDES = List.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST);

  public UndercutTrunk(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
    requires(Landshaper.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maxLogsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef start = Burrows.sunk(e);
    if (start == null) {
      return;
    }
    BlockRef stump = trunkBeside(start);
    if (stump != null) {
      Burrows.afterDig(player, start, (Burrows.Shaft shaft) -> fire(player, null, stump.location(),
          Mutations.farmed(stump), stump));
    }
  }

  /**
   * The trunk comes down as a staged wave from the stump up, each piece thrown as a falling block, and the logs fly to
   * the inventory; false where waves are not drawn.
   */
  private boolean fell(PlayerRef player, BlockRef stump, List<BlockRef> logs) {
    if (!ExcavationFidelity.waves()) {
      return false;
    }
    List<BlockRef> standing = new ArrayList<>();
    for (BlockRef log : logs) {
      if (!Mutations.farmed(log) && canBlockBreak(player, log.location())) {
        standing.add(log);
      }
    }
    standing.sort(Comparator.comparingInt(BlockRef::y));
    ThrownPort thrown = ThrownPort.current();
    return ExcavationFidelity.breakWave(player, standing, 1, 2, (BlockRef log) -> {
      if (!ItemKinds.isLog(log.type()) || !player.isOnline()) {
        return;
      }
      ItemRef wood = AdaptApi.platform().host().items().create(log.type(), 1);
      if (thrown.available()) {
        thrown.throwBlock(player, log.state(), log.center(), new Vec3(0.12D, 0.05D, 0.12D),
            ThrownSpec.builder(AdaptIds.EntityStyles.FELLED_TREE).spin(6D).lifetimeTicks(30).build());
      }
      log.setType(Id.minecraft("air"), true);
      ExcavationFinds.surface(player, log.center(), wood, null);
    }, null);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef stump = context(BlockRef.class);
    PlayerRef player = use.player();
    if (stump == null || !ItemKinds.isLog(stump.type())) {
      return Outcome.MISSED;
    }
    List<BlockRef> logs = tree(stump, byLevel(getConfig().maxLogsByLevel, use.level()));
    if (logs.isEmpty()) {
      return Outcome.MISSED;
    }
    if (fell(player, stump, logs)) {
      return Outcome.INSTANT;
    }
    int felled = 0;
    for (BlockRef log : logs) {
      if (Mutations.farmed(log) || !canBlockBreak(player, log.location())) {
        continue;
      }
      ItemRef wood = AdaptApi.platform().host().items().create(log.type(), 1);
      log.setType(Id.minecraft("air"), true);
      for (ItemRef leftover : player.inventory().addItem(wood)) {
        player.world().dropItem(player.location().position(), leftover);
      }
      felled++;
    }
    if (felled <= 0) {
      return Outcome.MISSED;
    }
    fx(stump.center(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_WOOD_BREAK, 1F, 0.7F);
    return Outcome.INSTANT;
  }

  /** The bottom log of a trunk standing beside the dug block, on the ground the shaft cuts into. */
  private static @Nullable BlockRef trunkBeside(BlockRef dug) {
    for (BlockFace side : SIDES) {
      BlockRef base = dug.relative(side).relative(BlockFace.UP);
      if (ItemKinds.isLog(base.type()) && !ItemKinds.isLog(base.relative(BlockFace.DOWN).type())) {
        return base;
      }
    }
    return null;
  }

  /** The logs joined to the stump above it, the stump itself left out; empty when no leaves crown them. */
  private List<BlockRef> tree(BlockRef stump, int limit) {
    WorldRef world = stump.world();
    Deque<BlockRef> open = new ArrayDeque<>();
    Set<Long> seen = new HashSet<>();
    List<BlockRef> logs = new ArrayList<>();
    boolean crowned = false;
    open.add(stump);
    seen.add(key(stump));
    int scanned = 0;
    while (!open.isEmpty() && logs.size() < limit && scanned++ < limit * 27) {
      BlockRef log = open.poll();
      for (int dx = -1; dx <= 1; dx++) {
        for (int dy = 0; dy <= 1; dy++) {
          for (int dz = -1; dz <= 1; dz++) {
            BlockRef next = world.blockAt(log.x() + dx, log.y() + dy, log.z() + dz);
            if (ItemKinds.isLeaves(next.type())) {
              crowned = true;
            }
            if (ItemKinds.isLog(next.type()) && next.y() > stump.y() - 1 && seen.add(key(next))) {
              open.add(next);
              logs.add(next);
            }
          }
        }
      }
    }
    return crowned ? (logs.size() > limit ? logs.subList(0, limit) : logs) : List.of();
  }

  private static long key(BlockRef block) {
    return (((long) block.x()) & 0x3FFFFFFL) << 38 | (((long) block.z()) & 0x3FFFFFFL) << 12 | (block.y() & 0xFFFL);
  }

  @ConfigDescription("A Burrow shaft beside a tree trunk fells the tree into your inventory, leaving the stump.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most logs one undercut fells at levels 1, 2 and 3.", impact = "Higher values fell bigger trees.")
    int[] maxLogsByLevel = {16, 32, 64};

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}

package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Kinetics leading Axes, second ability: a smash beside a tree shakes its logs loose into your inventory. */
public final class TimberQuake extends PairAbility<TimberQuake.Config> {
  private static final Id CUE_QUAKE = Id.adapt("kinetics/timber_quake");
  private static final int REACH = 2;
  private static final int MAX_VISITED = 512;
  private static final BlockFace[] FACES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
      BlockFace.EAST, BlockFace.WEST};
  private static final Id AIR = Id.minecraft("air");

  public TimberQuake(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().logsByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p == null || getActiveLevel(p) <= 0) {
      return;
    }
    BlockRef log = nearestLog(p);
    if (log != null) {
      fire(p, null, log.center(), Mutations.farmed(log), log);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef start = context(BlockRef.class);
    if (start == null) {
      return Outcome.MISSED;
    }
    PlayerRef p = use.player();
    List<BlockRef> logs = connectedLogs(start, byLevel(getConfig().logsByLevel, use.level()));
    ItemRef tool = ItemKinds.isAxe(p.inventory().offHand()) ? p.inventory().offHand() : p.inventory().mainHand();
    if (BreakWavePort.current().available()) {
      List<BlockRef> allowed = new ArrayList<>();
      for (BlockRef log : logs) {
        if (canBlockBreak(p, log.location())) {
          allowed.add(log);
        }
      }
      if (allowed.isEmpty()) {
        return Outcome.MISSED;
      }
      BreakWaveSpec wave = new BreakWaveSpec(1, 2, (BlockRef log) -> {
        for (ItemRef drop : log.drops(tool, p)) {
          FlyInPort.current().fly(drop, log.center(), p, FlyInSpec.SINGLE);
          for (ItemRef left : p.inventory().addItem(drop)) {
            p.world().dropItem(p.location().position(), left);
          }
        }
        log.setType(AIR, true);
      }, () -> shakeLeaves(p, allowed, tool, allowed.size() * getConfig().leavesPerLog));
      if (BreakWavePort.current().start(p, allowed, wave)) {
        cue(start.center(), KineticsKit.cue(CUE_QUAKE, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
        return Outcome.INSTANT;
      }
    }
    List<BlockRef> felledLogs = new ArrayList<>();
    for (BlockRef log : logs) {
      if (!canBlockBreak(p, log.location())) {
        continue;
      }
      for (ItemRef drop : log.drops(tool, p)) {
        for (ItemRef left : p.inventory().addItem(drop)) {
          p.world().dropItem(p.location().position(), left);
        }
      }
      log.setType(AIR, true);
      felledLogs.add(log);
    }
    if (felledLogs.isEmpty()) {
      return Outcome.MISSED;
    }
    shakeLeaves(p, felledLogs, tool, felledLogs.size() * getConfig().leavesPerLog);
    cue(start.center(), KineticsKit.cue(CUE_QUAKE, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
        .particle(Particles.CLOUD, 8, 0, 0.5D, 0, 0.5D, 0.03D)
        .sound(Sounds.BLOCK_WOOD_BREAK, 1F, 0.7F));
    return Outcome.INSTANT;
  }

  private BlockRef nearestLog(PlayerRef p) {
    BlockRef feet = p.world().blockAt(p.location());
    BlockRef best = null;
    int bestDistance = Integer.MAX_VALUE;
    for (int dx = -REACH; dx <= REACH; dx++) {
      for (int dz = -REACH; dz <= REACH; dz++) {
        for (int dy = 0; dy <= 2; dy++) {
          BlockRef block = feet.relative(dx, dy, dz);
          int distance = (dx * dx) + (dy * dy) + (dz * dz);
          if (distance < bestDistance && ItemKinds.isLog(block.type())) {
            best = block;
            bestDistance = distance;
          }
        }
      }
    }
    return best;
  }

  private static List<BlockRef> connectedLogs(BlockRef start, int cap) {
    List<BlockRef> found = new ArrayList<>();
    Set<BlockPos> seen = new HashSet<>();
    Deque<BlockRef> queue = new ArrayDeque<>();
    queue.add(start);
    seen.add(start.pos());
    while (!queue.isEmpty() && found.size() < cap && seen.size() < MAX_VISITED) {
      BlockRef block = queue.poll();
      found.add(block);
      for (int dx = -1; dx <= 1; dx++) {
        for (int dy = 0; dy <= 1; dy++) {
          for (int dz = -1; dz <= 1; dz++) {
            BlockRef next = block.relative(dx, dy, dz);
            if (seen.add(next.pos()) && ItemKinds.isLog(next.type()) && !Mutations.farmed(next)) {
              queue.add(next);
            }
          }
        }
      }
    }
    return found;
  }

  private void shakeLeaves(PlayerRef p, List<BlockRef> logs, ItemRef tool, int cap) {
    int shaken = 0;
    for (BlockRef log : logs) {
      for (BlockFace face : FACES) {
        if (shaken >= cap) {
          return;
        }
        BlockRef leaf = log.relative(face);
        if (ItemKinds.isLeaves(leaf.type()) && canBlockBreak(p, leaf.location()) && leaf.breakNaturally(tool)) {
          shaken++;
        }
      }
    }
  }

  @ConfigDescription("A mace smash beside a tree shakes its logs loose into your inventory, and its leaves come down.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most logs shaken loose at levels 1, 2 and 3.", impact = "Higher values fell bigger trees in one smash.")
    int[] logsByLevel = {8, 16, 24};
    @ConfigDoc(value = "Most leaves brought down per log felled.", impact = "Higher values clear more of the canopy.")
    int leavesPerLog = 2;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 20_000L, 15_000L};
    }
  }
}

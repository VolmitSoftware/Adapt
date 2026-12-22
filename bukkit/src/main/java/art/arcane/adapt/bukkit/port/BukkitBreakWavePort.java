package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.util.common.scheduling.Tasks;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Staged breaking on Bukkit: paces the server breaks and shows each block's destroy stages to nearby players through
 * vanilla block damage, so every client sees the wave. A block whose type changed while it was staged is left alone,
 * so a swapped block is never broken or paid out as the claimed one.
 */
public final class BukkitBreakWavePort implements BreakWavePort {
  static final int MAX_BLOCKS = 512;
  private static final double VIEW_RANGE_SQUARED = 48D * 48D;
  private static final AtomicInteger SOURCES = new AtomicInteger(-1_000_000);

  private final Delay delay;
  private final Stages stages;

  public BukkitBreakWavePort() {
    this(Tasks::runAt, BukkitBreakWavePort::showStage);
  }

  BukkitBreakWavePort(Delay delay, Stages stages) {
    this.delay = delay;
    this.stages = stages;
  }

  /** Runs {@code task} at {@code at} after {@code ticks}; false when it cannot be scheduled. */
  @FunctionalInterface
  interface Delay {
    boolean run(Loc at, Runnable task, int ticks);
  }

  /** Shows {@code block} cracked to {@code progress} (0 clears it) under the damage source {@code source}. */
  @FunctionalInterface
  interface Stages {
    void show(BlockRef block, float progress, int source);
  }

  @Override
  public boolean available() {
    return true;
  }

  @Override
  public boolean start(PlayerRef breaker, List<BlockRef> ordered, BreakWaveSpec spec) {
    if (ordered == null || ordered.isEmpty() || spec == null || ordered.size() > MAX_BLOCKS) {
      return false;
    }
    List<BlockRef> blocks = new ArrayList<>(ordered.size());
    for (BlockRef block : ordered) {
      if (block != null) {
        blocks.add(block);
      }
    }
    if (blocks.isEmpty()) {
      return false;
    }
    AtomicInteger remaining = new AtomicInteger(blocks.size());
    for (int index = 0; index < blocks.size(); index++) {
      BlockRef block = blocks.get(index);
      Id claimed = block.type();
      int source = SOURCES.getAndDecrement();
      int begin = index / spec.blocksPerTick();
      for (int stage = 0; stage < spec.stageTicks(); stage++) {
        float progress = (stage + 1F) / (spec.stageTicks() + 1F);
        delay.run(block.location(), () -> {
          if (!block.isAir() && block.type().equals(claimed)) {
            stages.show(block, progress, source);
          }
        }, begin + stage);
      }
      Runnable step = () -> {
        try {
          stages.show(block, 0F, source);
          breakOne(breaker, block, claimed, spec);
        } finally {
          finish(remaining, spec);
        }
      };
      if (!delay.run(block.location(), step, begin + spec.stageTicks())) {
        finish(remaining, spec);
      }
    }
    return true;
  }

  private static void finish(AtomicInteger remaining, BreakWaveSpec spec) {
    if (remaining.decrementAndGet() == 0 && spec.onDone() != null) {
      spec.onDone().run();
    }
  }

  static void breakOne(PlayerRef breaker, BlockRef block, Id claimed, BreakWaveSpec spec) {
    if (block.isAir() || !block.type().equals(claimed)) {
      return;
    }
    if (spec.onBreak() != null) {
      spec.onBreak().accept(block);
      return;
    }
    if (breaker == null || !breaker.isOnline() || !block.world().equals(breaker.world())) {
      return;
    }
    Player player = BukkitRefs.player(breaker);
    Block target = BukkitRefs.block(block);
    if (player != null && target != null) {
      player.breakBlock(target);
    }
  }

  private static void showStage(BlockRef block, float progress, int source) {
    Block target = BukkitRefs.block(block);
    if (target == null) {
      return;
    }
    Location at = target.getLocation();
    Location centre = at.clone().add(0.5D, 0.5D, 0.5D);
    for (Player viewer : target.getWorld().getPlayers()) {
      if (viewer.getLocation().distanceSquared(centre) <= VIEW_RANGE_SQUARED) {
        viewer.sendBlockDamage(at, progress, source);
      }
    }
  }
}

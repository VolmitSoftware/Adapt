package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Staged breaking as a platform with client-drawn waves runs it: block {@code i} breaks {@code i / blocksPerTick +
 * stageTicks} ticks after the start, and {@code onDone} runs after the last.
 */
final class FakeBreakWaves implements BreakWavePort {
  private final AtomicInteger running = new AtomicInteger();

  static FakeBreakWaves install() {
    FakeBreakWaves waves = new FakeBreakWaves();
    AdaptPorts.install(BreakWavePort.class, waves);
    return waves;
  }

  static void uninstall() {
    AdaptPorts.uninstall(BreakWavePort.class);
  }

  /** Whether a wave has blocks left to break. */
  boolean running() {
    return running.get() > 0;
  }

  @Override
  public boolean available() {
    return true;
  }

  @Override
  public boolean start(PlayerRef breaker, List<BlockRef> ordered, BreakWaveSpec spec) {
    running.incrementAndGet();
    AtomicInteger remaining = new AtomicInteger(ordered.size());
    for (int index = 0; index < ordered.size(); index++) {
      BlockRef block = ordered.get(index);
      Id claimed = block.type();
      long delay = Math.max(1L, (index / spec.blocksPerTick()) + spec.stageTicks());
      AdaptApi.scheduler().runAt(block.location(), () -> {
        if (block.type().equals(claimed) && spec.onBreak() != null) {
          spec.onBreak().accept(block);
        }
        if (remaining.decrementAndGet() == 0) {
          running.decrementAndGet();
          if (spec.onDone() != null) {
            spec.onDone().run();
          }
        }
      }, delay);
    }
    return true;
  }
}

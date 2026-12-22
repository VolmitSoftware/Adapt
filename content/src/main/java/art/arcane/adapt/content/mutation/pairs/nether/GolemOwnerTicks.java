package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.PlayerRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.LongSupplier;

/**
 * One repeating task per online owner of golems, on the owner's thread. The task runs while the owner keeps the ability
 * and ends with the player's quit, a level of 0 or the ability's unregister.
 */
final class GolemOwnerTicks {
  private final Map<UUID, Run> runs = new ConcurrentHashMap<>();
  private final LongSupplier period;
  private final BiConsumer<PlayerRef, Long> tick;

  /** {@code tick} gets the owner and how many times the task has run for them, from 0. */
  GolemOwnerTicks(LongSupplier period, BiConsumer<PlayerRef, Long> tick) {
    this.period = period;
    this.tick = tick;
  }

  void start(PlayerRef owner) {
    Run run = new Run();
    if (runs.putIfAbsent(owner.uuid(), run) != null) {
      return;
    }
    long every = Math.max(1L, period.getAsLong());
    run.task = AdaptApi.scheduler().repeatEntity(owner, () -> tick.accept(owner, run.count++), every, every,
        () -> runs.remove(owner.uuid(), run));
  }

  void stop(PlayerRef owner) {
    Run run = runs.remove(owner.uuid());
    if (run != null && run.task != null) {
      run.task.cancel();
    }
  }

  void stopAll() {
    for (Map.Entry<UUID, Run> entry : List.copyOf(runs.entrySet())) {
      runs.remove(entry.getKey(), entry.getValue());
      if (entry.getValue().task != null) {
        entry.getValue().task.cancel();
      }
    }
  }

  boolean running(PlayerRef owner) {
    return runs.containsKey(owner.uuid());
  }

  private static final class Run {
    private volatile TaskHandle task;
    private long count;
  }
}

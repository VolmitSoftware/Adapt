package art.arcane.adapt.engine.world;

import java.util.ArrayList;
import java.util.List;
import java.util.NavigableMap;
import java.util.NavigableSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * The checkpoints one player still waits for. A stored write answers every checkpoint asked for up to that write and
 * none asked for later; a failed one answers a checkpoint only when no other write holding its state is still running.
 */
final class PlayerCheckpoints {
  private final NavigableMap<Long, CompletableFuture<Void>> waiting = new TreeMap<>();
  private final NavigableSet<Long> running = new TreeSet<>();
  private long writes;

  synchronized boolean isWaiting() {
    return !waiting.isEmpty();
  }

  CompletableFuture<Void> begin(Supplier<CompletableFuture<Void>> write) {
    CompletableFuture<Void> checkpoint = new CompletableFuture<>();
    start(checkpoint, write);
    return checkpoint;
  }

  /** For an ordinary save. It replaces the queued write, so it must answer the checkpoints that write carried. */
  void carry(Supplier<CompletableFuture<Void>> write) {
    start(null, write);
  }

  private void start(CompletableFuture<Void> checkpoint, Supplier<CompletableFuture<Void>> write) {
    long number;
    synchronized (this) {
      number = ++writes;
      running.add(number);
      if (checkpoint != null) {
        waiting.put(number, checkpoint);
      }
    }
    CompletableFuture<Void> outcome;
    try {
      outcome = write.get();
    } catch (RuntimeException | Error refused) {
      answer(number, refused);
      throw refused;
    }
    outcome.whenComplete((ignored, failure) -> answer(number, failure));
  }

  private void answer(long number, Throwable failure) {
    List<CompletableFuture<Void>> answered;
    synchronized (this) {
      running.remove(number);
      NavigableMap<Long, CompletableFuture<Void>> settled = failure == null ? waiting.headMap(number, true)
          : running.isEmpty() ? waiting : waiting.tailMap(running.last(), false);
      answered = new ArrayList<>(settled.values());
      settled.clear();
    }
    for (CompletableFuture<Void> checkpoint : answered) {
      if (failure == null) {
        checkpoint.complete(null);
      } else {
        checkpoint.completeExceptionally(failure);
      }
    }
  }
}

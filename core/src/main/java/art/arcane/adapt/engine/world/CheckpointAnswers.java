package art.arcane.adapt.engine.world;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Checkpoint answers decided while the persistence queue holds a lock. Give them once it is free: a callback may save
 * again, or wait for a thread that needs the same lock.
 */
final class CheckpointAnswers {
  private final List<Runnable> answers = new ArrayList<>();

  void complete(CompletableFuture<Void> checkpoint) {
    if (!checkpoint.isDone()) {
      answers.add(() -> checkpoint.complete(null));
    }
  }

  void fail(CompletableFuture<Void> checkpoint, String reason) {
    if (!checkpoint.isDone()) {
      answers.add(() -> checkpoint.completeExceptionally(new IllegalStateException(reason)));
    }
  }

  void give() {
    for (Runnable answer : answers) {
      answer.run();
    }
  }
}

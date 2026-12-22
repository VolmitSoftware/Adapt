package art.arcane.adapt.api.world;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Runs {@link BuildBatch}es, one at a time per player, under a server-wide budget of blocks per tick, and keeps each
 * player's undo journal. Builds and undos share the one slot per player. Needs a running core.
 */
@ApiStatus.AvailableSince("1.0.0")
public final class BuildBatches {
  private static final List<BiConsumer<BuildBatch, BuildResult>> PLACED = new CopyOnWriteArrayList<>();
  private static final Map<UUID, Deque<BuildBatch>> QUEUED = new ConcurrentHashMap<>();

  private BuildBatches() {
  }

  /** Starts the batch; false when the player already runs one or the batch is empty. */
  public static boolean start(BuildBatch batch) {
    return Engine.bridge().builds().start(tracked(Objects.requireNonNull(batch, "batch")));
  }

  /**
   * Starts the batch now, or queues it to start when the player's running batch, undo or redo ends, after any batch
   * queued before it. A queued batch whose player leaves, or whose turn comes after a cancelled run, ends
   * {@link BuildResult.Stop#CANCELLED} without running. False only when the batch is empty.
   */
  public static boolean startAfter(PlayerRef player, BuildBatch batch) {
    Objects.requireNonNull(batch, "batch");
    if (batch.steps().isEmpty()) {
      return false;
    }
    UUID id = Objects.requireNonNull(player, "player").uuid();
    Deque<BuildBatch> queue = QUEUED.computeIfAbsent(id, (UUID ignored) -> new ArrayDeque<>());
    synchronized (queue) {
      if (queue.isEmpty() && start(batch)) {
        return true;
      }
      queue.addLast(batch);
    }
    return true;
  }

  /**
   * Hears every batch that placed at least one block, when it ends, on the player's thread, with the batch (its owner,
   * player and {@link BuildBatch#paid}) and what it did. Cancel the subscription to stop.
   */
  public static Subscription onPlaced(BiConsumer<BuildBatch, BuildResult> listener) {
    BiConsumer<BuildBatch, BuildResult> added = Objects.requireNonNull(listener, "listener");
    PLACED.add(added);
    return () -> PLACED.remove(added);
  }

  /**
   * Undoes the player's newest undoable batch made by one of {@code owners} within {@code maxAgeMillis}, paced like a
   * batch, and refunds what it placed. With {@code redoMillis} above 0 the undo is kept that long for one
   * {@link #redo}. False when nothing can be undone or the player already runs something.
   */
  public static boolean undo(PlayerRef player, Collection<Id> owners, long maxAgeMillis, int pace, long redoMillis,
                             Consumer<BuildResult> done) {
    return Engine.bridge().builds().undo(Objects.requireNonNull(player, "player"), Objects.requireNonNull(owners, "owners"),
        maxAgeMillis, Math.max(1, pace), redoMillis, then(player, Objects.requireNonNull(done, "done")));
  }

  /**
   * As {@link #undo(PlayerRef, Collection, long, int, long, Consumer)}; {@code removed} hears each block the moment it
   * is cleared, newest placement first, with the state it had.
   */
  public static boolean undo(PlayerRef player, Collection<Id> owners, long maxAgeMillis, int pace, long redoMillis,
                             BiConsumer<BlockRef, BlockStateRef> removed, Consumer<BuildResult> done) {
    return Engine.bridge().builds().undo(Objects.requireNonNull(player, "player"), Objects.requireNonNull(owners, "owners"),
        maxAgeMillis, Math.max(1, pace), redoMillis, Objects.requireNonNull(removed, "removed"),
        then(player, Objects.requireNonNull(done, "done")));
  }

  /**
   * Places back the player's kept undo when one of its blocks lies within {@code radius} of {@code near}, as a batch
   * of {@code owner} paid from the inventory. False when none is kept, it ran out, it is elsewhere, or the player
   * already runs something.
   */
  public static boolean redo(PlayerRef player, Adaptation<?> owner, BlockRef near, double radius, int pace,
                             Consumer<BuildResult> done) {
    return Engine.bridge().builds().redo(Objects.requireNonNull(player, "player"), Objects.requireNonNull(owner, "owner"),
        Objects.requireNonNull(near, "near"), radius, Math.max(1, pace),
        then(player, Objects.requireNonNull(done, "done")));
  }

  /** Whether a batch, undo or redo of the player is running now. */
  public static boolean isRunning(PlayerRef player) {
    return Engine.bridge().builds().isRunning(Objects.requireNonNull(player, "player"));
  }

  /** Stops the player's batch or undo and drops the batches queued behind it; what it changed so far stays. */
  public static void cancel(PlayerRef player) {
    Engine.bridge().builds().cancel(Objects.requireNonNull(player, "player"));
  }

  /** How many undoable batches the player's journal holds, of every owner. */
  public static int undoable(PlayerRef player) {
    return Engine.bridge().builds().undoable(Objects.requireNonNull(player, "player"));
  }

  private static BuildBatch tracked(BuildBatch batch) {
    Consumer<BuildResult> own = batch.onDone();
    BuildBatch[] self = new BuildBatch[1];
    self[0] = batch.withDone((BuildResult result) -> {
      try {
        own.accept(result);
      } finally {
        if (result.placed() > 0) {
          placed(self[0], result);
        }
        next(batch.player(), result);
      }
    });
    return self[0];
  }

  private static Consumer<BuildResult> then(PlayerRef player, Consumer<BuildResult> done) {
    return (BuildResult result) -> {
      try {
        done.accept(result);
      } finally {
        next(player, result);
      }
    };
  }

  private static void placed(BuildBatch batch, BuildResult result) {
    for (BiConsumer<BuildBatch, BuildResult> listener : PLACED) {
      try {
        listener.accept(batch, result);
      } catch (RuntimeException failure) {
        AdaptApi.log().warn("A build listener failed: " + failure.getMessage());
      }
    }
  }

  /** Starts the next queued batch once the run before it ended; a cancelled run drops the whole queue. */
  private static void next(PlayerRef player, BuildResult ended) {
    Deque<BuildBatch> queue = QUEUED.get(player.uuid());
    if (queue == null) {
      return;
    }
    List<BuildBatch> dropped = List.of();
    synchronized (queue) {
      if (ended.stop() == BuildResult.Stop.CANCELLED || !player.isOnline()) {
        dropped = List.copyOf(queue);
        queue.clear();
      } else {
        BuildBatch waiting = queue.peekFirst();
        if (waiting != null && start(waiting)) {
          queue.removeFirst();
        }
      }
      if (queue.isEmpty()) {
        QUEUED.remove(player.uuid(), queue);
      }
    }
    for (BuildBatch batch : dropped) {
      batch.onDone().accept(new Dropped());
    }
  }

  /** The end of a queued batch that never ran. */
  private record Dropped() implements BuildResult {
    @Override
    public int placed() {
      return 0;
    }

    @Override
    public int broken() {
      return 0;
    }

    @Override
    public int undone() {
      return 0;
    }

    @Override
    public int skipped() {
      return 0;
    }

    @Override
    public Stop stop() {
      return Stop.CANCELLED;
    }

    @Override
    public List<BlockRef> blocks() {
      return List.of();
    }
  }
}

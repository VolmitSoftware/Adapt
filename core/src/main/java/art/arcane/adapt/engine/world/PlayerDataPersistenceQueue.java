package art.arcane.adapt.engine.world;

import art.arcane.adapt.AdaptEnvironment;
import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.util.common.io.SQLManager;

import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.StandardOpenOption;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

public class PlayerDataPersistenceQueue implements AutoCloseable {
  private static final CompletableFuture<Void> NO_CHECKPOINT = CompletableFuture.completedFuture(null);
  private static final String CHECKPOINT_REFUSED = "Player data checkpoint was not accepted";
  private static final String DELETE_JOURNAL_HEADER = "ADAPT_DELETE_JOURNAL_V1";
  private static final String DELETE_JOURNAL_SAVE = "SAVE";
  private static final String SQL_RECOVERY_HEADER = "ADAPT_SQL_RECOVERY_V1";
  private static final int DELETE_OPERATION_LOCK_COUNT = 1_024;
  private static final long DEFAULT_SHUTDOWN_TIMEOUT_MS = 30_000L;
  private static final int SQL_BATCH_SIZE = 128;
  private static final long SQL_BATCH_GATHER_MILLIS = 25L;
  private static final long[] RETRY_BACKOFF_MILLIS = {50L, 250L, 1_000L};
  private static final Object[] DELETE_OPERATION_LOCKS = createDeleteOperationLocks();
  private static final boolean WINDOWS = File.separatorChar == '\\';

  private final Host host;
  private final ExecutorService ioExecutor;
  private final RetryScheduler retryScheduler;
  private final RetryScheduler sqlBatchScheduler;
  private final Map<UUID, SaveRequest> pendingSaves = new ConcurrentHashMap<>();
  private final Map<UUID, DeleteRequest> pendingDeletes = new ConcurrentHashMap<>();
  private final Set<CompletableFuture<SQLManager.TokenMutationResult>> pendingMutations =
      ConcurrentHashMap.newKeySet();
  private final Set<UUID> drainTokens = ConcurrentHashMap.newKeySet();
  private final Object lifecycleLock = new Object();
  private final AtomicBoolean acceptingTasks = new AtomicBoolean(true);
  private final AtomicBoolean sqlDrainScheduled = new AtomicBoolean();
  private final AtomicLong deleteRevision = new AtomicLong();

  public PlayerDataPersistenceQueue(Host host) {
    this(host, createPersistenceExecutor());
  }

  private PlayerDataPersistenceQueue(Host host, ScheduledExecutorService ioExecutor) {
    this(host, ioExecutor,
        (task, delayMillis) -> ioExecutor.schedule(task, delayMillis, TimeUnit.MILLISECONDS),
        (task, delayMillis) -> ioExecutor.schedule(task, delayMillis, TimeUnit.MILLISECONDS));
  }

  PlayerDataPersistenceQueue(Host host, ExecutorService ioExecutor) {
    this(host, ioExecutor,
        (task, delayMillis) -> ioExecutor.execute(task),
        (task, delayMillis) -> ioExecutor.execute(task));
  }

  PlayerDataPersistenceQueue(Host host, ExecutorService ioExecutor, RetryScheduler retryScheduler) {
    this(host, ioExecutor, retryScheduler, (task, delayMillis) -> ioExecutor.execute(task));
  }

  private PlayerDataPersistenceQueue(Host host, ExecutorService ioExecutor, RetryScheduler retryScheduler,
                                     RetryScheduler sqlBatchScheduler) {
    this.host = Objects.requireNonNull(host);
    this.ioExecutor = Objects.requireNonNull(ioExecutor);
    this.retryScheduler = Objects.requireNonNull(retryScheduler);
    this.sqlBatchScheduler = Objects.requireNonNull(sqlBatchScheduler);
  }

  public int pendingCount() {
    return pendingSaves.size() + pendingDeletes.size() + pendingMutations.size();
  }

  public void queueSave(UUID uuid, String json, File localFile) {
    queueSave(uuid, json == null ? null : ProfileSnapshot.of(json), localFile, PlayerDataPurgeGuard.generation(uuid));
  }

  void queueSave(FencedPlayerSnapshot snapshot, File localFile, long purgeGeneration) {
    Objects.requireNonNull(snapshot);
    queueSave(snapshot.playerId(), snapshot.profile(), localFile, purgeGeneration, snapshot);
  }

  void queueSave(UUID uuid, ProfileSnapshot profile, File localFile, long purgeGeneration) {
    queueSave(uuid, profile, localFile, purgeGeneration, null);
  }

  CompletableFuture<Void> checkpoint(FencedPlayerSnapshot snapshot, File localFile, long purgeGeneration) {
    CompletableFuture<Void> completion = new CompletableFuture<>();
    queueSave(snapshot.playerId(), snapshot.profile(), localFile, purgeGeneration, snapshot, completion, true);
    return completion;
  }

  CompletableFuture<Void> checkpoint(UUID owner, ProfileSnapshot profile, File localFile, long purgeGeneration) {
    CompletableFuture<Void> completion = new CompletableFuture<>();
    queueSave(owner, profile, localFile, purgeGeneration, null, completion, true);
    return completion;
  }

  private void queueSave(UUID uuid, ProfileSnapshot profile, File localFile, long purgeGeneration,
                         FencedPlayerSnapshot fencedSnapshot) {
    queueSave(uuid, profile, localFile, purgeGeneration, fencedSnapshot, NO_CHECKPOINT, false);
  }

  private void queueSave(UUID uuid, ProfileSnapshot profile, File localFile, long purgeGeneration,
                         FencedPlayerSnapshot fencedSnapshot, CompletableFuture<Void> completion, boolean checkpoint) {
    if (uuid == null || profile == null || !acceptingTasks.get()
        || !PlayerDataPurgeGuard.allowsSave(uuid, purgeGeneration)) {
      completion.completeExceptionally(new IllegalStateException(CHECKPOINT_REFUSED));
      return;
    }

    SaveTarget target;
    try {
      target = captureSaveTarget(localFile);
      if (checkpoint && target instanceof LocalSaveTarget local) {
        target = new LocalSaveTarget(local.file(), true);
      }
    } catch (RuntimeException error) {
      AdaptEnvironment.warn("Failed to capture player data save target for " + uuid + ": " + error.getMessage());
      AdaptEnvironment.error(error);
      completion.completeExceptionally(new IllegalStateException(CHECKPOINT_REFUSED));
      return;
    }
    if (target instanceof SqlSaveTarget && fencedSnapshot == null) {
      AdaptEnvironment.warn("Refusing unfenced SQL player data save for " + uuid);
      completion.completeExceptionally(new IllegalStateException(CHECKPOINT_REFUSED));
      return;
    }

    SaveRequest request = new SaveRequest(uuid, profile, fencedSnapshot, purgeGeneration, target, 0, completion);
    CheckpointAnswers answers = new CheckpointAnswers();
    synchronized (deleteOperationLock(uuid)) {
      synchronized (lifecycleLock) {
        admitSaveLocked(request, answers);
      }
    }
    answers.give();
  }

  private void admitSaveLocked(SaveRequest request, CheckpointAnswers answers) {
    UUID uuid = request.uuid();
    if (!acceptingTasks.get() || !PlayerDataPurgeGuard.allowsSave(uuid, request.purgeGeneration())) {
      answers.fail(request.completion(), CHECKPOINT_REFUSED);
      return;
    }
    DeleteRequest activeDelete = pendingDeletes.get(uuid);
    if (activeDelete != null) {
      saveAfterDeleteLocked(request, activeDelete, answers);
      return;
    }
    SaveRequest current = pendingSaves.get(uuid);
    if (!canReplacePendingSave(current, request)) {
      answers.fail(request.completion(), CHECKPOINT_REFUSED);
      return;
    }
    pendingSaves.put(uuid, request);
    if (current != null) {
      answers.fail(current.completion(), "Player data checkpoint was superseded before persistence");
    }
    scheduleDrain(uuid, answers);
  }

  private void saveAfterDeleteLocked(SaveRequest request, DeleteRequest activeDelete, CheckpointAnswers answers) {
    UUID uuid = request.uuid();
    if (hasInvalidDeleteJournal(activeDelete.deleteMarker())) {
      AdaptEnvironment.warn("Refusing to replace invalid player data deletion journal for " + uuid + ": "
          + activeDelete.deleteMarker().getAbsolutePath());
      answers.fail(request.completion(), CHECKPOINT_REFUSED);
      return;
    }
    long revision = nextDeleteRevision(activeDelete.deleteMarker(), activeDelete);
    DeleteRequest replacement = activeDelete.withSuccessor(request, revision);
    try {
      replacement.journalSuccessor();
    } catch (IOException error) {
      AdaptEnvironment.warn("Failed to attach player data save behind deletion for " + uuid + ": " + error.getMessage());
      AdaptEnvironment.error(error);
      pendingSaves.put(uuid, request);
      answers.fail(request.completion(), CHECKPOINT_REFUSED);
      return;
    }
    pendingSaves.remove(uuid);
    if (!pendingDeletes.replace(uuid, activeDelete, replacement)) {
      AdaptEnvironment.warn("Failed to replace the active player data deletion for " + uuid
          + " after its successor journal was written.");
      answers.fail(request.completion(), CHECKPOINT_REFUSED);
      return;
    }
    answers.complete(request.completion());
    submitDelete(replacement);
  }

  boolean queueReset(UUID uuid, String json, File localFile, long purgeGeneration) {
    if (uuid == null || json == null || !acceptingTasks.get()
        || !PlayerDataPurgeGuard.allowsSave(uuid, purgeGeneration)
        || AdaptConfig.get().getSql().usesDatabase()) {
      return false;
    }

    File capturedFile = Objects.requireNonNull(localFile, "Local player data file is required").getAbsoluteFile();
    File deleteMarker = deleteMarkerFile(capturedFile);
    SaveTarget target;
    try {
      target = captureSaveTarget(capturedFile);
    } catch (RuntimeException error) {
      AdaptEnvironment.warn("Failed to capture player data reset target for " + uuid + ": " + error.getMessage());
      AdaptEnvironment.error(error);
      return false;
    }

    SaveRequest successor = new SaveRequest(uuid, ProfileSnapshot.of(json), null, purgeGeneration, target, 0, NO_CHECKPOINT);
    Object operationLock = deleteOperationLock(uuid);
    SaveRequest discarded;
    synchronized (operationLock) {
      synchronized (lifecycleLock) {
        if (!acceptingTasks.get() || !PlayerDataPurgeGuard.allowsSave(uuid, purgeGeneration)) {
          return false;
        }

        DeleteRequest activeDelete = pendingDeletes.get(uuid);
        if (hasInvalidDeleteJournal(deleteMarker)) {
          AdaptEnvironment.warn("Refusing to reset player data while its deletion journal is invalid: "
              + deleteMarker.getAbsolutePath());
          return false;
        }
        long revision = nextDeleteRevision(deleteMarker, activeDelete);
        DeleteRequest replacement;
        if (activeDelete == null) {
          replacement = new DeleteRequest(uuid, capturedFile, sqlRecoveryFile(capturedFile),
              deleteMarker, revision, successor, operationLock, 0);
        } else {
          replacement = activeDelete.withSuccessor(successor, revision);
        }

        try {
          replacement.journalSuccessor();
        } catch (IOException error) {
          AdaptEnvironment.warn("Failed to persist the player data reset journal for " + uuid + ": " + error.getMessage());
          AdaptEnvironment.error(error);
          return false;
        }

        discarded = pendingSaves.remove(uuid);
        if (activeDelete == null) {
          pendingDeletes.put(uuid, replacement);
          submitDelete(replacement);
        } else if (pendingDeletes.replace(uuid, activeDelete, replacement)) {
          submitDelete(replacement);
        } else {
          AdaptEnvironment.warn("Failed to replace the active player data deletion for " + uuid
              + " after its reset journal was written.");
        }
      }
    }
    failDiscarded(discarded);
    return true;
  }

  /** The JSON of the newest pending save, or null. This thread writes the text if no other has yet. */
  String getPendingSave(UUID uuid) {
    SaveRequest request = pendingSave(uuid);
    return request == null ? null : request.json();
  }

  boolean hasPendingSave(UUID uuid) {
    return pendingSave(uuid) != null;
  }

  private SaveRequest pendingSave(UUID uuid) {
    SaveRequest request = uuid == null ? null : pendingSaves.get(uuid);
    if (request != null) {
      return request;
    }
    DeleteRequest deleteRequest = uuid == null ? null : pendingDeletes.get(uuid);
    return deleteRequest == null ? null : deleteRequest.successor();
  }

  FencedPlayerSnapshot getPendingFencedSnapshot(UUID uuid) {
    SaveRequest request = uuid == null ? null : pendingSaves.get(uuid);
    if (request != null && request.fencedSnapshot() != null) {
      return request.fencedSnapshot();
    }
    DeleteRequest deleteRequest = uuid == null ? null : pendingDeletes.get(uuid);
    return deleteRequest == null || deleteRequest.successor() == null
        ? null
        : deleteRequest.successor().fencedSnapshot();
  }

  boolean hasPendingDelete(UUID uuid) {
    return uuid != null && pendingDeletes.containsKey(uuid);
  }

  void discardFencedSaves(UUID uuid, UUID currentOwnerToken, long currentEpoch) {
    if (uuid == null || currentOwnerToken == null) {
      return;
    }
    failDiscarded(takeFencedSave(uuid, snapshot -> !snapshot.belongsTo(currentOwnerToken, currentEpoch)));
  }

  void discardFencedSavesBefore(UUID uuid, long minimumEpoch) {
    if (uuid == null || minimumEpoch < 1L) {
      return;
    }
    failDiscarded(takeFencedSave(uuid, snapshot -> snapshot.epoch() < minimumEpoch));
  }

  void discardPredecessorSaves(UUID uuid, UUID predecessorToken, long predecessorEpoch) {
    if (uuid == null || predecessorToken == null) {
      return;
    }
    failDiscarded(takeFencedSave(uuid, snapshot -> snapshot.belongsTo(predecessorToken, predecessorEpoch)));
  }

  private SaveRequest takeFencedSave(UUID uuid, Predicate<FencedPlayerSnapshot> discarded) {
    synchronized (deleteOperationLock(uuid)) {
      SaveRequest request = pendingSaves.get(uuid);
      FencedPlayerSnapshot snapshot = request == null ? null : request.fencedSnapshot();
      return snapshot != null && discarded.test(snapshot) && pendingSaves.remove(uuid, request) ? request : null;
    }
  }

  /** Call this holding no queue lock: whoever waits on the checkpoint may save again from its callback. */
  private static void failDiscarded(SaveRequest request) {
    if (request != null) {
      request.completion().completeExceptionally(
          new IllegalStateException("Player data checkpoint was discarded before persistence"));
    }
  }

  public void queueDelete(UUID uuid, File localFile) {
    if (uuid == null || !acceptingTasks.get() || AdaptConfig.get().getSql().usesDatabase()) {
      return;
    }

    File capturedFile = Objects.requireNonNull(localFile, "Local player data file is required").getAbsoluteFile();
    File recoveryFile = sqlRecoveryFile(capturedFile);
    File deleteMarker = deleteMarkerFile(capturedFile);
    Object operationLock = deleteOperationLock(uuid);
    SaveRequest discarded;
    synchronized (operationLock) {
      synchronized (lifecycleLock) {
        if (!acceptingTasks.get()) {
          return;
        }
        if (hasInvalidDeleteJournal(deleteMarker)) {
          AdaptEnvironment.warn("Refusing to delete player data while its deletion journal is invalid: "
              + deleteMarker.getAbsolutePath());
          return;
        }
        long revision = nextDeleteRevision(deleteMarker, null);
        DeleteRequest request = new DeleteRequest(uuid, capturedFile, recoveryFile, deleteMarker,
            revision, null, operationLock, 0);
        try {
          writeDeleteMarker(deleteMarker, revision);
        } catch (IOException error) {
          AdaptEnvironment.warn("Failed to persist player data deletion marker for " + uuid + ": " + error.getMessage());
          AdaptEnvironment.error(error);
        }
        discarded = pendingSaves.remove(uuid);
        pendingDeletes.put(uuid, request);
        submitDelete(request);
      }
    }
    failDiscarded(discarded);
  }

  boolean resumeDeleteThenSave(UUID uuid, File localFile, DeleteJournal journal) {
    if (uuid == null || journal == null || !journal.valid()
        || !journal.hasSuccessor() || !acceptingTasks.get()
        || AdaptConfig.get().getSql().usesDatabase()) {
      return false;
    }

    SaveTarget successorTarget;
    try {
      successorTarget = captureSaveTarget(localFile);
    } catch (RuntimeException error) {
      AdaptEnvironment.warn("Failed to resume delete-then-save journal for " + uuid + ": " + error.getMessage());
      AdaptEnvironment.error(error);
      return false;
    }

    File capturedFile = Objects.requireNonNull(localFile, "Local player data file is required").getAbsoluteFile();
    File recoveryFile = sqlRecoveryFile(capturedFile);
    File deleteMarker = deleteMarkerFile(capturedFile);
    SaveRequest successor = new SaveRequest(uuid, ProfileSnapshot.of(journal.successorJson()), null,
        PlayerDataPurgeGuard.generation(uuid), successorTarget, 0, NO_CHECKPOINT);
    Object operationLock = deleteOperationLock(uuid);
    DeleteRequest request = new DeleteRequest(uuid, capturedFile, recoveryFile, deleteMarker,
        journal.revision(), successor, operationLock, 0);
    deleteRevision.accumulateAndGet(journal.revision(), Math::max);

    SaveRequest discarded;
    boolean resumed;
    synchronized (operationLock) {
      synchronized (lifecycleLock) {
        if (!acceptingTasks.get()) {
          return false;
        }
        DeleteRequest activeDelete = pendingDeletes.get(uuid);
        if (activeDelete != null && activeDelete.revision() >= journal.revision()) {
          return true;
        }
        discarded = pendingSaves.remove(uuid);
        if (activeDelete == null) {
          pendingDeletes.put(uuid, request);
          resumed = true;
        } else {
          resumed = pendingDeletes.replace(uuid, activeDelete, request);
        }
        if (resumed) {
          submitDelete(request);
        }
      }
    }
    failDiscarded(discarded);
    return resumed;
  }

  CompletableFuture<SQLManager.TokenMutationResult> resetFencedData(
      UUID uuid, String json, File localFile, long purgeGeneration) {
    if (uuid == null || json == null
        || !PlayerDataPurgeGuard.allowsSave(uuid, purgeGeneration)) {
      return CompletableFuture.failedFuture(
          new IllegalArgumentException("Fenced reset requires valid player data and generation"));
    }
    return submitFencedMutation(uuid, localFile, sqlManager ->
        sqlManager.resetFencedData(uuid, json));
  }

  CompletableFuture<SQLManager.TokenMutationResult> purgeFencedData(UUID uuid, File localFile) {
    if (uuid == null) {
      return CompletableFuture.failedFuture(
          new IllegalArgumentException("Fenced purge requires a player UUID"));
    }
    return submitFencedMutation(uuid, localFile, sqlManager ->
        sqlManager.purgeFencedData(uuid));
  }

  private CompletableFuture<SQLManager.TokenMutationResult> submitFencedMutation(
      UUID uuid, File localFile, FencedMutation mutation) {
    if (!acceptingTasks.get() || !AdaptConfig.get().getSql().usesDatabase()) {
      return CompletableFuture.failedFuture(
          new IllegalStateException("Fenced SQL mutation is unavailable"));
    }
    SQLManager sqlManager = host.sqlManager();
    if (sqlManager == null) {
      return CompletableFuture.failedFuture(
          new IllegalStateException("SQL persistence is enabled without an active manager"));
    }

    File capturedFile = Objects.requireNonNull(
        localFile, "Local player data file is required").getAbsoluteFile();
    CompletableFuture<SQLManager.TokenMutationResult> completion = new CompletableFuture<>();
    pendingMutations.add(completion);
    completion.whenComplete((result, error) -> pendingMutations.remove(completion));
    executeFencedMutation(
        uuid, capturedFile, sqlManager, mutation, completion, 0, null);
    return completion;
  }

  private void executeFencedMutation(
      UUID uuid,
      File localFile,
      SQLManager sqlManager,
      FencedMutation mutation,
      CompletableFuture<SQLManager.TokenMutationResult> completion,
      int attempt,
      Throwable previousFailure
  ) {
    if (completion.isDone()) {
      return;
    }
    if (!acceptingTasks.get()) {
      completion.completeExceptionally(new IllegalStateException(
          "Persistence queue shut down during fenced SQL mutation", previousFailure));
      return;
    }
    try {
      ioExecutor.execute(() -> {
        Throwable failure = null;
        SQLManager.TokenMutationResult result = null;
        try {
          result = mutation.execute(sqlManager);
        } catch (Throwable error) {
          failure = error;
        }
        if (result != null && result.successful() && result.newToken() != null) {
          completeFencedMutation(uuid, localFile, result, completion);
          return;
        }
        Throwable terminalFailure = failure == null
            ? new IllegalStateException("SQL manager rejected the fenced mutation")
            : failure;
        retryFencedMutation(
            uuid, localFile, sqlManager, mutation, completion, attempt, terminalFailure);
      });
    } catch (RejectedExecutionException error) {
      completion.completeExceptionally(error);
    }
  }

  private void retryFencedMutation(
      UUID uuid,
      File localFile,
      SQLManager sqlManager,
      FencedMutation mutation,
      CompletableFuture<SQLManager.TokenMutationResult> completion,
      int attempt,
      Throwable failure
  ) {
    if (attempt >= RETRY_BACKOFF_MILLIS.length || !acceptingTasks.get()) {
      completion.completeExceptionally(failure);
      return;
    }
    try {
      retryScheduler.schedule(
          () -> executeFencedMutation(
              uuid, localFile, sqlManager, mutation, completion, attempt + 1, failure),
          RETRY_BACKOFF_MILLIS[attempt]
      );
    } catch (RejectedExecutionException error) {
      error.addSuppressed(failure);
      completion.completeExceptionally(error);
    }
  }

  private void completeFencedMutation(
      UUID uuid,
      File localFile,
      SQLManager.TokenMutationResult result,
      CompletableFuture<SQLManager.TokenMutationResult> completion
  ) {
    SaveRequest discarded;
    synchronized (deleteOperationLock(uuid)) {
      discarded = takeFencedSave(uuid,
          snapshot -> !snapshot.belongsTo(result.newToken().ownerToken(), result.newToken().epoch()));
      pendingDeletes.remove(uuid);
    }
    try {
      Files.deleteIfExists(localFile.toPath());
      Files.deleteIfExists(sqlRecoveryFile(localFile).toPath());
      Files.deleteIfExists(deleteMarkerFile(localFile).toPath());
    } catch (IOException error) {
      AdaptEnvironment.warn("Fenced SQL mutation committed for " + uuid
          + " but stale local persistence files could not be removed: " + error.getMessage());
      AdaptEnvironment.error(error);
    }
    completion.complete(result);
    // By now a reset has marked the player, so a callback cannot queue the old data again.
    failDiscarded(discarded);
  }

  public void flushAndShutdown(long timeoutMs) {
    synchronized (lifecycleLock) {
      acceptingTasks.set(false);
      ioExecutor.shutdown();
    }
    long boundedTimeout = Math.max(0L, timeoutMs);
    boolean terminated = awaitTermination(boundedTimeout);
    if (!terminated) {
      AdaptEnvironment.warn("Timed out waiting for player data persistence queue to drain with " + pendingCount() + " operation(s) remaining. Forcing shutdown.");
      ioExecutor.shutdownNow();
      terminated = awaitTermination(Math.max(1_000L, boundedTimeout / 2L));
    }

    CheckpointAnswers answers = new CheckpointAnswers();
    if (terminated) {
      persistPendingFallbacksSynchronously(answers);
    } else {
      AdaptEnvironment.warn("Player data persistence executor did not terminate; skipped synchronous fallback to avoid racing newer writes.");
    }
    for (SaveRequest request : pendingSaves.values()) {
      answers.fail(request.completion(), "Adapt shut down before the player data checkpoint was stored");
    }
    answers.give();

    failPendingMutations();

    if (pendingCount() > 0) {
      AdaptEnvironment.warn("Player data persistence shutdown left " + pendingCount() + " operation(s) pending for recovery.");
    }
  }

  private void failPendingMutations() {
    IllegalStateException failure = new IllegalStateException(
        "Adapt shut down before the fenced SQL mutation completed");
    for (CompletableFuture<SQLManager.TokenMutationResult> mutation :
        List.copyOf(pendingMutations)) {
      mutation.completeExceptionally(failure);
    }
  }

  @Override
  public void close() {
    flushAndShutdown(DEFAULT_SHUTDOWN_TIMEOUT_MS);
  }

  private static ScheduledExecutorService createPersistenceExecutor() {
    ScheduledThreadPoolExecutor executor = (ScheduledThreadPoolExecutor) Executors.newScheduledThreadPool(1, new ThreadFactory() {
      private int threadId;

      @Override
      public Thread newThread(Runnable runnable) {
        Thread thread = new Thread(runnable, "Adapt PlayerData IO " + (++threadId));
        thread.setDaemon(true);
        thread.setUncaughtExceptionHandler((current, error) -> {
          AdaptEnvironment.warn("Uncaught async persistence exception in " + current.getName() + ": " + error.getMessage());
          AdaptEnvironment.error(error);
        });
        return thread;
      }
    });
    executor.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
    executor.setContinueExistingPeriodicTasksAfterShutdownPolicy(false);
    executor.setRemoveOnCancelPolicy(true);
    return executor;
  }

  private static Object[] createDeleteOperationLocks() {
    Object[] locks = new Object[DELETE_OPERATION_LOCK_COUNT];
    for (int index = 0; index < locks.length; index++) {
      locks[index] = new Object();
    }
    return locks;
  }

  private static Object deleteOperationLock(UUID uuid) {
    int hash = uuid.hashCode();
    hash ^= hash >>> 16;
    return DELETE_OPERATION_LOCKS[hash & (DELETE_OPERATION_LOCKS.length - 1)];
  }

  private long nextDeleteRevision(File deleteMarker, DeleteRequest activeDelete) {
    long revisionFloor = activeDelete == null ? 0L : activeDelete.revision();
    DeleteJournal journal = readDeleteJournal(deleteMarker);
    if (journal.valid()) {
      revisionFloor = Math.max(revisionFloor, journal.revision());
    }
    deleteRevision.accumulateAndGet(revisionFloor, Math::max);
    return deleteRevision.incrementAndGet();
  }

  private static boolean hasInvalidDeleteJournal(File deleteMarker) {
    return deleteMarker.exists() && !readDeleteJournal(deleteMarker).valid();
  }

  private static boolean canReplacePendingSave(SaveRequest current, SaveRequest replacement) {
    if (current == null || current.fencedSnapshot() == null || replacement.fencedSnapshot() == null) {
      return true;
    }
    FencedPlayerSnapshot existing = current.fencedSnapshot();
    FencedPlayerSnapshot incoming = replacement.fencedSnapshot();
    if (!existing.belongsTo(incoming.ownerToken(), incoming.epoch())) {
      if (incoming.epoch() < existing.epoch()) {
        return false;
      }
      if (incoming.epoch() == existing.epoch()) {
        AdaptEnvironment.warn("Refusing conflicting player data owners at fence epoch "
            + incoming.epoch() + " for " + incoming.playerId());
        return false;
      }
      return true;
    }
    if (incoming.sequence() < existing.sequence()) {
      return false;
    }
    if (incoming.sequence() == existing.sequence()) {
      if (!incoming.json().equals(existing.json())) {
        AdaptEnvironment.warn("Refusing conflicting player data snapshots at sequence "
            + incoming.sequence() + " for " + incoming.playerId());
      }
      return false;
    }
    return true;
  }

  private SaveTarget captureSaveTarget(File localFile) {
    File capturedFile = Objects.requireNonNull(localFile, "Local player data file is required").getAbsoluteFile();
    File recoveryFile = sqlRecoveryFile(capturedFile);
    if (AdaptConfig.get().getSql().usesDatabase()) {
      SQLManager sqlManager = host.sqlManager();
      return new SqlSaveTarget(sqlManager, recoveryFile);
    }

    return new LocalSaveTarget(capturedFile, false);
  }

  private void scheduleDrain(UUID uuid, CheckpointAnswers answers) {
    if (!acceptingTasks.get() || pendingDeletes.containsKey(uuid)) {
      return;
    }

    SaveRequest request = pendingSaves.get(uuid);
    if (request == null) {
      return;
    }
    if (request.target() instanceof SqlSaveTarget) {
      scheduleSqlDrain(answers);
      return;
    }
    if (!drainTokens.add(uuid)) {
      return;
    }

    if (!submitDrain(uuid)) {
      failUnlessShuttingDown(request, "Player data checkpoint scheduling was rejected", answers);
      drainTokens.remove(uuid);
    }
  }

  /** A shutdown tries to store pending saves once more and answers their checkpoints itself. */
  private void failUnlessShuttingDown(SaveRequest request, String reason, CheckpointAnswers answers) {
    if (acceptingTasks.get()) {
      answers.fail(request.completion(), reason);
    }
  }

  private boolean submitDrain(UUID uuid) {
    try {
      ioExecutor.execute(() -> drain(uuid));
      return true;
    } catch (RejectedExecutionException error) {
      AdaptEnvironment.verbose("Rejected player data save task for " + uuid + " because the queue is shutting down.");
      return false;
    }
  }

  private void drain(UUID uuid) {
    CheckpointAnswers answers = new CheckpointAnswers();
    SaveRequest terminalFailure = null;
    boolean retryScheduled = false;
    try {
      while (true) {
        if (pendingDeletes.containsKey(uuid)) {
          return;
        }

        SaveRequest request = pendingSaves.get(uuid);
        if (request == null) {
          return;
        }
        if (request.target() instanceof SqlSaveTarget) {
          scheduleSqlDrain(answers);
          return;
        }

        try {
          String json = request.json();
          // Writing the text takes long enough for a newer save or a purge to replace this one.
          if (pendingSaves.get(uuid) != request) {
            continue;
          }
          request.target().persist(request.uuid(), json);
        } catch (Throwable error) {
          if (pendingSaves.get(uuid) != request) {
            continue;
          }

          logSaveFailure(request, error);
          if (acceptingTasks.get() && request.attempt() < RETRY_BACKOFF_MILLIS.length) {
            SaveRequest retry = request.retry();
            if (!pendingSaves.replace(uuid, request, retry)) {
              continue;
            }

            long delayMillis = RETRY_BACKOFF_MILLIS[request.attempt()];
            if (scheduleRetry(uuid, delayMillis)) {
              retryScheduled = true;
              return;
            }
            terminalFailure = retry;
            return;
          }

          terminalFailure = request;
          return;
        }

        if (pendingSaves.remove(uuid, request)) {
          answers.complete(request.completion());
          return;
        }
      }
    } finally {
      if (!retryScheduled) {
        releaseDrain(uuid, terminalFailure, answers);
      }
      answers.give();
    }
  }

  private boolean scheduleRetry(UUID uuid, long delayMillis) {
    try {
      retryScheduler.schedule(() -> drain(uuid), delayMillis);
      return true;
    } catch (RejectedExecutionException error) {
      AdaptEnvironment.verbose("Rejected player data save retry for " + uuid + " because the queue is shutting down.");
      return false;
    }
  }

  private void scheduleSqlDrain(CheckpointAnswers answers) {
    if (!acceptingTasks.get() || !sqlDrainScheduled.compareAndSet(false, true)) {
      return;
    }
    if (!submitSqlDrain()) {
      for (SaveRequest request : pendingSaves.values()) {
        if (request.target() instanceof SqlSaveTarget) {
          failUnlessShuttingDown(request, "SQL player data checkpoint scheduling was rejected", answers);
        }
      }
      sqlDrainScheduled.set(false);
    }
  }

  private boolean submitSqlDrain() {
    try {
      sqlBatchScheduler.schedule(this::drainSqlBatches, SQL_BATCH_GATHER_MILLIS);
      return true;
    } catch (RejectedExecutionException error) {
      AdaptEnvironment.verbose("Rejected player data SQL batch task because the queue is shutting down.");
      return false;
    }
  }

  private void drainSqlBatches() {
    boolean retryScheduled = false;
    try {
      while (true) {
        SqlBatch batch = captureSqlBatch();
        if (batch.requests().isEmpty()) {
          return;
        }

        SqlBatchOutcome outcome = persistSqlBatch(batch);
        if (outcome == SqlBatchOutcome.SUCCESS) {
          continue;
        }
        retryScheduled = outcome == SqlBatchOutcome.RETRY_SCHEDULED;
        return;
      }
    } finally {
      if (!retryScheduled) {
        releaseSqlDrain();
      }
    }
  }

  private SqlBatch captureSqlBatch() {
    List<SaveRequest> requests = new ArrayList<>(SQL_BATCH_SIZE);
    SQLManager selectedManager = null;
    boolean managerSelected = false;
    for (SaveRequest request : pendingSaves.values()) {
      UUID uuid = request.uuid();
      if (request.exhausted() || pendingDeletes.containsKey(uuid)
          || pendingSaves.get(uuid) != request
          || !(request.target() instanceof SqlSaveTarget target)) {
        continue;
      }
      if (!managerSelected) {
        selectedManager = target.sqlManager();
        managerSelected = true;
      }
      if (target.sqlManager() != selectedManager) {
        continue;
      }
      requests.add(request);
      if (requests.size() == SQL_BATCH_SIZE) {
        break;
      }
    }
    return new SqlBatch(selectedManager, requests);
  }

  private SqlBatchOutcome persistSqlBatch(SqlBatch batch) {
    Throwable failure = null;
    List<SQLManager.FencedWriteResult> results = null;
    try {
      if (batch.sqlManager() == null) {
        throw new IllegalStateException("SQL persistence was selected without an active SQL manager");
      }
      results = batch.sqlManager().updateFencedDataBatch(fencedUpdates(batch.requests()));
    } catch (Throwable error) {
      failure = error;
    }

    if (results == null || results.size() != batch.requests().size()) {
      return failSqlBatch(batch.requests(), failure);
    }

    CheckpointAnswers answers = new CheckpointAnswers();
    List<SaveRequest> retryableFailures = new ArrayList<>();
    List<FencedPlayerSnapshot> fencedOff = new ArrayList<>();
    for (int index = 0; index < batch.requests().size(); index++) {
      SaveRequest request = batch.requests().get(index);
      SQLManager.FencedWriteResult result = results.get(index);
      Object operationLock = deleteOperationLock(request.uuid());
      synchronized (operationLock) {
        if (pendingSaves.get(request.uuid()) != request) {
          continue;
        }
        if (result == null || result.status() == SQLManager.FencedWriteStatus.FAILED) {
          retryableFailures.add(request);
          continue;
        }
        SqlSaveTarget target = (SqlSaveTarget) request.target();
        try {
          if (result.status() == SQLManager.FencedWriteStatus.FENCED) {
            target.persistForShutdown(request.uuid(), request.json(), request.fencedSnapshot());
            fencedOff.add(request.fencedSnapshot());
          } else {
            target.completeCommittedWrite(request.fencedSnapshot());
          }
          pendingSaves.remove(request.uuid(), request);
          if (result.status() == SQLManager.FencedWriteStatus.FENCED) {
            answers.fail(request.completion(), "Player data ownership changed before checkpoint");
          } else if (result.status() == SQLManager.FencedWriteStatus.SUPERSEDED) {
            answers.fail(request.completion(), "Player data checkpoint was superseded in storage");
          } else {
            answers.complete(request.completion());
          }
        } catch (Throwable error) {
          AdaptEnvironment.warn("SQL player data post-write handling failed for " + request.uuid()
              + ": " + error.getMessage());
          AdaptEnvironment.error(error);
          retryableFailures.add(request);
        }
      }
    }
    answers.give();
    // The host takes its own player lock here, and it saves while holding that lock, so never call it under ours.
    for (FencedPlayerSnapshot snapshot : fencedOff) {
      notifyFenceLost(snapshot);
    }
    return retryableFailures.isEmpty()
        ? SqlBatchOutcome.SUCCESS
        : retrySqlRequests(retryableFailures);
  }

  private static List<SQLManager.FencedDataUpdate> fencedUpdates(List<SaveRequest> requests) {
    List<SQLManager.FencedDataUpdate> updates = new ArrayList<>(requests.size());
    for (SaveRequest request : requests) {
      FencedPlayerSnapshot snapshot = request.fencedSnapshot();
      if (snapshot == null) {
        throw new IllegalStateException(
            "SQL player data save is missing ownership metadata for " + request.uuid());
      }
      updates.add(new SQLManager.FencedDataUpdate(
          snapshot.playerId(),
          snapshot.ownerToken().toString(),
          snapshot.epoch(),
          snapshot.sequence(),
          snapshot.json()
      ));
    }
    return updates;
  }

  private void notifyFenceLost(FencedPlayerSnapshot snapshot) {
    if (snapshot == null) {
      return;
    }
    try {
      host.fenceLost(snapshot.playerId(), snapshot.ownerToken(), snapshot.epoch());
    } catch (Throwable error) {
      AdaptEnvironment.warn("Failed to report the lost persistence fence for " + snapshot.playerId()
          + ": " + error.getMessage());
      AdaptEnvironment.error(error);
    }
  }

  private SqlBatchOutcome failSqlBatch(List<SaveRequest> requests, Throwable failure) {
    if (failure == null) {
      AdaptEnvironment.warn("SQL manager rejected a player data batch containing " + requests.size() + " profile(s).");
    } else {
      AdaptEnvironment.warn("Failed to save a SQL player data batch containing " + requests.size()
          + " profile(s): " + failure.getMessage());
      AdaptEnvironment.error(failure);
    }

    return retrySqlRequests(requests);
  }

  private SqlBatchOutcome retrySqlRequests(List<SaveRequest> requests) {
    CheckpointAnswers answers = new CheckpointAnswers();
    SqlBatchOutcome outcome = retrySqlRequests(requests, answers);
    answers.give();
    return outcome;
  }

  private SqlBatchOutcome retrySqlRequests(List<SaveRequest> requests, CheckpointAnswers answers) {
    long retryDelayMillis = 0L;
    List<SaveRequest> retries = new ArrayList<>(requests.size());
    boolean terminalFailure = false;
    boolean recoveryRetryRequired = false;
    for (SaveRequest request : requests) {
      UUID uuid = request.uuid();
      synchronized (deleteOperationLock(uuid)) {
        if (pendingSaves.get(uuid) != request) {
          continue;
        }
        if (acceptingTasks.get() && request.attempt() < RETRY_BACKOFF_MILLIS.length) {
          SaveRequest retry = request.retry();
          if (pendingSaves.replace(uuid, request, retry)) {
            retryDelayMillis = Math.max(retryDelayMillis, RETRY_BACKOFF_MILLIS[request.attempt()]);
            retries.add(retry);
          }
        } else if (retainTerminalSqlRequestLocked(request, answers)) {
          terminalFailure = true;
        } else {
          recoveryRetryRequired = true;
        }
      }
    }

    if (!retries.isEmpty()) {
      if (scheduleSqlRetry(retryDelayMillis)) {
        return SqlBatchOutcome.RETRY_SCHEDULED;
      }
      for (SaveRequest retry : retries) {
        synchronized (deleteOperationLock(retry.uuid())) {
          if (pendingSaves.get(retry.uuid()) != retry) {
            continue;
          }
          if (retainTerminalSqlRequestLocked(retry, answers)) {
            terminalFailure = true;
          } else {
            recoveryRetryRequired = true;
          }
        }
      }
    }
    if (recoveryRetryRequired && acceptingTasks.get()
        && scheduleSqlRetry(RETRY_BACKOFF_MILLIS[RETRY_BACKOFF_MILLIS.length - 1])) {
      return SqlBatchOutcome.RETRY_SCHEDULED;
    }
    return terminalFailure || recoveryRetryRequired
        ? SqlBatchOutcome.TERMINAL_FAILURE
        : SqlBatchOutcome.SUCCESS;
  }

  private boolean retainTerminalSqlRequestLocked(SaveRequest request, CheckpointAnswers answers) {
    answers.fail(request.completion(), "SQL player data checkpoint failed");
    try {
      request.target().persistForShutdown(
          request.uuid(), request.json(), request.fencedSnapshot());
    } catch (Throwable error) {
      AdaptEnvironment.warn("Failed to retain terminal SQL player data for " + request.uuid()
          + ": " + error.getMessage());
      AdaptEnvironment.error(error);
      return false;
    }
    return pendingSaves.replace(request.uuid(), request, request.terminalFailure());
  }

  private boolean scheduleSqlRetry(long delayMillis) {
    try {
      retryScheduler.schedule(this::drainSqlBatches, delayMillis);
      return true;
    } catch (RejectedExecutionException error) {
      AdaptEnvironment.verbose("Rejected player data SQL batch retry because the queue is shutting down.");
      return false;
    }
  }

  private void releaseSqlDrain() {
    CheckpointAnswers answers = new CheckpointAnswers();
    synchronized (lifecycleLock) {
      sqlDrainScheduled.set(false);
      if (acceptingTasks.get() && hasDrainableSqlSave()) {
        scheduleSqlDrain(answers);
      }
    }
    answers.give();
  }

  private boolean hasDrainableSqlSave() {
    for (SaveRequest request : pendingSaves.values()) {
      if (!request.exhausted()
          && !pendingDeletes.containsKey(request.uuid())
          && request.target() instanceof SqlSaveTarget) {
        return true;
      }
    }
    return false;
  }

  private void submitDelete(DeleteRequest request) {
    try {
      ioExecutor.execute(() -> drainDelete(request));
    } catch (RejectedExecutionException error) {
      AdaptEnvironment.verbose("Rejected player data delete task for " + request.uuid() + " because the queue is shutting down.");
    }
  }

  private void drainDelete(DeleteRequest request) {
    UUID uuid = request.uuid();
    Object operationLock = request.operationLock();
    synchronized (operationLock) {
      if (pendingDeletes.get(uuid) != request) {
        return;
      }
      try {
        request.ensureMarker();
      } catch (Throwable error) {
        handleDeleteFailureLocked(request, error);
        return;
      }
    }

    try {
      request.persistStorage();
    } catch (Throwable error) {
      synchronized (operationLock) {
        handleDeleteFailureLocked(request, error);
      }
      return;
    }

    CheckpointAnswers answers = new CheckpointAnswers();
    synchronized (operationLock) {
      if (pendingDeletes.get(uuid) != request) {
        return;
      }
      try {
        request.clearMarker();
      } catch (Throwable error) {
        handleDeleteFailureLocked(request, error);
        return;
      }
      if (pendingDeletes.remove(uuid, request)) {
        scheduleDrain(uuid, answers);
      }
    }
    answers.give();
  }

  private void handleDeleteFailureLocked(DeleteRequest request, Throwable error) {
    UUID uuid = request.uuid();
    logDeleteFailure(request, error);
    if (pendingDeletes.get(uuid) != request
        || !acceptingTasks.get()
        || request.attempt() >= RETRY_BACKOFF_MILLIS.length) {
      return;
    }
    DeleteRequest retry = request.retry();
    if (!pendingDeletes.replace(uuid, request, retry)) {
      return;
    }
    long delayMillis = RETRY_BACKOFF_MILLIS[request.attempt()];
    try {
      retryScheduler.schedule(() -> drainDelete(retry), delayMillis);
    } catch (RejectedExecutionException rejected) {
      AdaptEnvironment.verbose("Rejected player data delete retry for " + uuid + " because the queue is shutting down.");
    }
  }

  private void releaseDrain(UUID uuid, SaveRequest terminalFailure, CheckpointAnswers answers) {
    if (terminalFailure != null) {
      failUnlessShuttingDown(terminalFailure, "Player data checkpoint failed", answers);
    }
    drainTokens.remove(uuid);
    SaveRequest latest = pendingSaves.get(uuid);
    if (latest != null && latest != terminalFailure && acceptingTasks.get()) {
      scheduleDrain(uuid, answers);
    }
  }

  private void logSaveFailure(SaveRequest request, Throwable error) {
    int attempt = request.attempt() + 1;
    int maximum = RETRY_BACKOFF_MILLIS.length + 1;
    AdaptEnvironment.warn("Failed to save player data for " + request.uuid() + " on attempt " + attempt + "/" + maximum + ": " + error.getMessage());
    AdaptEnvironment.error(error);
  }

  private void logDeleteFailure(DeleteRequest request, Throwable error) {
    int attempt = request.attempt() + 1;
    int maximum = RETRY_BACKOFF_MILLIS.length + 1;
    AdaptEnvironment.warn("Failed to delete player data for " + request.uuid() + " on attempt " + attempt + "/" + maximum + ": " + error.getMessage());
    AdaptEnvironment.error(error);
  }

  private boolean awaitTermination(long timeoutMs) {
    try {
      return ioExecutor.awaitTermination(timeoutMs, TimeUnit.MILLISECONDS);
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      AdaptEnvironment.warn("Interrupted while shutting down player data persistence queue.");
      ioExecutor.shutdownNow();
      return ioExecutor.isTerminated();
    }
  }

  private void persistPendingFallbacksSynchronously(CheckpointAnswers answers) {
    for (DeleteRequest request : List.copyOf(pendingDeletes.values())) {
      UUID uuid = request.uuid();
      synchronized (request.operationLock()) {
        if (pendingDeletes.get(uuid) != request) {
          continue;
        }

        SaveRequest successor = pendingSaves.get(uuid);
        if (successor != null) {
          try {
            long revision = nextDeleteRevision(request.deleteMarker(), request);
            DeleteRequest replacement = request.withSuccessor(successor, revision);
            replacement.journalSuccessor();
            pendingSaves.remove(uuid, successor);
            if (pendingDeletes.replace(uuid, request, replacement)) {
              pendingDeletes.remove(uuid, replacement);
            }
            answers.complete(successor.completion());
          } catch (Throwable error) {
            AdaptEnvironment.warn("Final player data delete-then-save journal failed for " + uuid + ": " + error.getMessage());
            AdaptEnvironment.error(error);
          }
          continue;
        }

        if (request.successor() != null) {
          try {
            request.journalSuccessor();
            pendingDeletes.remove(uuid, request);
          } catch (Throwable error) {
            AdaptEnvironment.warn("Final player data delete-then-save journal failed for " + uuid + ": " + error.getMessage());
            AdaptEnvironment.error(error);
          }
          continue;
        }

        try {
          request.ensureMarker();
          request.persistStorage();
          request.clearMarker();
          pendingDeletes.remove(uuid, request);
        } catch (Throwable error) {
          AdaptEnvironment.warn("Final player data deletion failed for " + uuid + ": " + error.getMessage());
          AdaptEnvironment.error(error);
        }
      }
    }

    for (SaveRequest request : List.copyOf(pendingSaves.values())) {
      synchronized (deleteOperationLock(request.uuid())) {
        persistFallbackLocked(request, answers);
      }
    }
  }

  private void persistFallbackLocked(SaveRequest request, CheckpointAnswers answers) {
    UUID uuid = request.uuid();
    if (pendingSaves.get(uuid) != request || pendingDeletes.containsKey(uuid)) {
      return;
    }
    if (!PlayerDataPurgeGuard.allowsSave(uuid, request.purgeGeneration())) {
      pendingSaves.remove(uuid, request);
      answers.fail(request.completion(), "Player data was purged before the checkpoint was stored");
      return;
    }

    try {
      request.target().persistForShutdown(
          request.uuid(), request.json(), request.fencedSnapshot());
    } catch (Throwable error) {
      AdaptEnvironment.warn("Final player data fallback failed for " + uuid + ": " + error.getMessage());
      AdaptEnvironment.error(error);
      return;
    }
    pendingSaves.remove(uuid, request);
    // A recovery file is only a candidate for the next load; another server can claim the player before it is read.
    if (request.target() instanceof SqlSaveTarget) {
      answers.fail(request.completion(), "SQL player data checkpoint was only kept for recovery at shutdown");
    } else {
      answers.complete(request.completion());
    }
  }

  @FunctionalInterface
  interface RetryScheduler {
    void schedule(Runnable task, long delayMillis) throws RejectedExecutionException;
  }

  @FunctionalInterface
  private interface FencedMutation {
    SQLManager.TokenMutationResult execute(SQLManager sqlManager);
  }

  private interface SaveTarget {
    void persist(UUID uuid, String json) throws Exception;

    void persistForShutdown(UUID uuid, String json, FencedPlayerSnapshot snapshot) throws Exception;
  }

  private record LocalSaveTarget(File file, boolean requireAtomicMove) implements SaveTarget {
    @Override
    public void persist(UUID uuid, String json) throws IOException {
      writeSnapshot(file, json, requireAtomicMove);
    }

    @Override
    public void persistForShutdown(UUID uuid, String json, FencedPlayerSnapshot snapshot)
        throws IOException {
      persist(uuid, json);
    }
  }

  private record SqlSaveTarget(SQLManager sqlManager, File recoveryFile) implements SaveTarget {
    @Override
    public void persist(UUID uuid, String json) throws IOException {
      throw new IOException("Fenced SQL writes require an ownership snapshot");
    }

    private void completeCommittedWrite(FencedPlayerSnapshot snapshot) throws IOException {
      deleteRecoveryFileIfOwned(recoveryFile, snapshot);
    }

    @Override
    public void persistForShutdown(UUID uuid, String json, FencedPlayerSnapshot snapshot)
        throws IOException {
      if (snapshot == null) {
        throw new IOException("Cannot retain SQL player data without ownership metadata");
      }
      writeSqlRecovery(recoveryFile, snapshot);
    }
  }

  static void writeSnapshot(File file, String json) throws IOException {
    writeSnapshot(file, json, false);
  }

  private static void writeAtomicSnapshot(File file, String json) throws IOException {
    writeSnapshot(file, json, true);
  }

  private static void writeSnapshot(File file, String json, boolean requireAtomicMove) throws IOException {
    Path target = Objects.requireNonNull(file).toPath().toAbsolutePath();
    Path parent = Objects.requireNonNull(target.getParent(), "Player data target requires a parent directory");
    Files.createDirectories(parent);
    Path temporary = Files.createTempFile(parent, target.getFileName().toString() + ".", ".tmp");
    try {
      Files.writeString(temporary, json, StandardCharsets.UTF_8);
      if (requireAtomicMove) {
        try (FileChannel staging = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
          staging.force(true);
        }
      }
      try {
        Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
      } catch (AtomicMoveNotSupportedException error) {
        if (requireAtomicMove) {
          throw error;
        }
        Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
      }
      if (requireAtomicMove && !WINDOWS) {
        try (FileChannel directory = FileChannel.open(parent, StandardOpenOption.READ)) {
          directory.force(true);
        }
      }
    } finally {
      Files.deleteIfExists(temporary);
    }
  }

  static File sqlRecoveryFile(File localFile) {
    File absolute = Objects.requireNonNull(localFile).getAbsoluteFile();
    return new File(absolute.getParentFile(), absolute.getName() + ".pending-sql");
  }

  static File deleteMarkerFile(File localFile) {
    File absolute = Objects.requireNonNull(localFile).getAbsoluteFile();
    return new File(absolute.getParentFile(), absolute.getName() + ".pending-delete");
  }

  static void writeSqlRecovery(File recoveryFile, FencedPlayerSnapshot snapshot) throws IOException {
    String envelope = SQL_RECOVERY_HEADER + "\n"
        + snapshot.playerId() + "\n"
        + snapshot.ownerToken() + "\n"
        + snapshot.epoch() + "\n"
        + snapshot.sequence() + "\n"
        + snapshot.json();
    writeAtomicSnapshot(recoveryFile, envelope);
  }

  static SqlRecoverySnapshot readSqlRecovery(File recoveryFile) {
    if (recoveryFile == null || !recoveryFile.exists()) {
      return SqlRecoverySnapshot.invalid();
    }
    try {
      String content = Files.readString(recoveryFile.toPath(), StandardCharsets.UTF_8);
      String[] fields = content.split("\n", 6);
      if (fields.length != 6 || !SQL_RECOVERY_HEADER.equals(fields[0])) {
        return SqlRecoverySnapshot.invalid();
      }
      UUID playerId = UUID.fromString(fields[1]);
      UUID ownerToken = UUID.fromString(fields[2]);
      long epoch = Long.parseLong(fields[3]);
      long sequence = Long.parseLong(fields[4]);
      return SqlRecoverySnapshot.valid(
          new FencedPlayerSnapshot(playerId, ownerToken, epoch, sequence, fields[5]));
    } catch (IOException | IllegalArgumentException error) {
      AdaptEnvironment.warn("Failed to inspect SQL player data recovery file " + recoveryFile.getAbsolutePath()
          + ": " + error.getMessage());
      AdaptEnvironment.error(error);
      return SqlRecoverySnapshot.invalid();
    }
  }

  private static void writeDeleteMarker(File deleteMarker, long revision) throws IOException {
    writeAtomicSnapshot(deleteMarker, Long.toString(revision));
  }

  private static void writeDeleteSaveJournal(File deleteMarker, long revision, String json) throws IOException {
    writeAtomicSnapshot(deleteMarker, DELETE_JOURNAL_HEADER + "\n" + revision + "\n"
        + DELETE_JOURNAL_SAVE + "\n" + json);
  }

  static DeleteJournal readDeleteJournal(File deleteMarker) {
    if (deleteMarker == null || !deleteMarker.exists()) {
      return DeleteJournal.invalid();
    }
    try {
      String content = Files.readString(deleteMarker.toPath(), StandardCharsets.UTF_8);
      String[] fields = content.split("\n", 4);
      if (fields.length == 4 && DELETE_JOURNAL_HEADER.equals(fields[0])
          && DELETE_JOURNAL_SAVE.equals(fields[2])) {
        long revision = Long.parseLong(fields[1]);
        if (revision > 0L && revision < Long.MAX_VALUE) {
          return DeleteJournal.save(revision, fields[3]);
        }
        return DeleteJournal.invalid();
      }
      try {
        long revision = Long.parseLong(content.trim());
        return revision > 0L && revision < Long.MAX_VALUE
            ? DeleteJournal.deleteOnly(revision)
            : DeleteJournal.invalid();
      } catch (NumberFormatException ignored) {
        return DeleteJournal.invalid();
      }
    } catch (IOException | NumberFormatException error) {
      AdaptEnvironment.warn("Failed to inspect player data deletion journal " + deleteMarker.getAbsolutePath()
          + ": " + error.getMessage());
      AdaptEnvironment.error(error);
      return DeleteJournal.invalid();
    }
  }

  private static boolean deleteMarkerIfOwned(File deleteMarker, long revision) throws IOException {
    if (!deleteMarker.exists()) {
      return true;
    }
    if (readDeleteJournal(deleteMarker).revision() != revision) {
      return false;
    }
    Files.deleteIfExists(deleteMarker.toPath());
    return !deleteMarker.exists();
  }

  private static void deleteRecoveryFile(File recoveryFile) throws IOException {
    Files.deleteIfExists(recoveryFile.toPath());
    if (recoveryFile.exists()) {
      throw new IOException("SQL recovery data file remains after deletion: "
          + recoveryFile.getAbsolutePath());
    }
  }

  private static boolean deleteRecoveryFileIfOwned(File recoveryFile,
                                                   FencedPlayerSnapshot snapshot) throws IOException {
    if (!recoveryFile.exists()) {
      return true;
    }
    SqlRecoverySnapshot recovery = readSqlRecovery(recoveryFile);
    if (!recovery.valid() || !snapshot.equals(recovery.snapshot())) {
      return false;
    }
    deleteRecoveryFile(recoveryFile);
    return true;
  }

  static void deleteAdoptedRecovery(File recoveryFile, UUID predecessorToken,
                                    long predecessorEpoch) throws IOException {
    if (!recoveryFile.exists()) {
      return;
    }
    SqlRecoverySnapshot recovery = readSqlRecovery(recoveryFile);
    if (recovery.valid()
        && recovery.snapshot().belongsTo(predecessorToken, predecessorEpoch)) {
      deleteRecoveryFile(recoveryFile);
    }
  }

  private static void deleteRecoveryFileBestEffort(File recoveryFile) {
    try {
      deleteRecoveryFile(recoveryFile);
    } catch (IOException error) {
      AdaptEnvironment.verbose("Failed to delete superseded SQL recovery data file "
          + recoveryFile.getAbsolutePath() + ": " + error.getMessage());
    }
  }

  private record SaveRequest(UUID uuid, ProfileSnapshot profile, FencedPlayerSnapshot fencedSnapshot,
                             long purgeGeneration, SaveTarget target, int attempt,
                             CompletableFuture<Void> completion) {
    private String json() {
      return profile.json();
    }

    /** The pending map compares requests under its lock, where writing a profile's text would hold up other saves. */
    @Override
    public boolean equals(Object other) {
      return this == other;
    }

    @Override
    public int hashCode() {
      return System.identityHashCode(this);
    }

    private SaveRequest retry() {
      return new SaveRequest(uuid, profile, fencedSnapshot, purgeGeneration, target, attempt + 1, completion);
    }

    private SaveRequest terminalFailure() {
      return new SaveRequest(
          uuid, profile, fencedSnapshot, purgeGeneration, target, RETRY_BACKOFF_MILLIS.length + 1, completion);
    }

    private boolean exhausted() {
      return attempt > RETRY_BACKOFF_MILLIS.length;
    }
  }

  private record SqlBatch(SQLManager sqlManager, List<SaveRequest> requests) {
  }

  record DeleteJournal(long revision, String successorJson, boolean valid) {
    private static DeleteJournal save(long revision, String successorJson) {
      return new DeleteJournal(revision, successorJson, true);
    }

    private static DeleteJournal deleteOnly(long revision) {
      return new DeleteJournal(revision, null, true);
    }

    private static DeleteJournal invalid() {
      return new DeleteJournal(-1L, null, false);
    }

    boolean hasSuccessor() {
      return valid && successorJson != null;
    }
  }

  record SqlRecoverySnapshot(FencedPlayerSnapshot snapshot, boolean valid) {
    private static SqlRecoverySnapshot valid(FencedPlayerSnapshot snapshot) {
      return new SqlRecoverySnapshot(snapshot, true);
    }

    private static SqlRecoverySnapshot invalid() {
      return new SqlRecoverySnapshot(null, false);
    }
  }

  private enum SqlBatchOutcome {
    SUCCESS,
    RETRY_SCHEDULED,
    TERMINAL_FAILURE
  }

  private record DeleteRequest(UUID uuid, File localFile, File recoveryFile, File deleteMarker,
                               long revision, SaveRequest successor, Object operationLock, int attempt) {
    private DeleteRequest retry() {
      return new DeleteRequest(uuid, localFile, recoveryFile, deleteMarker,
          revision, successor, operationLock, attempt + 1);
    }

    private DeleteRequest withSuccessor(SaveRequest latest, long successorRevision) {
      return new DeleteRequest(uuid, localFile, recoveryFile, deleteMarker,
          successorRevision, latest, operationLock, 0);
    }

    private void journalSuccessor() throws IOException {
      if (successor == null) {
        throw new IOException("Delete-then-save journal requires a successor snapshot");
      }
      writeDeleteSaveJournal(deleteMarker, revision, successor.json());
      deleteRecoveryFileBestEffort(recoveryFile);
    }

    private void ensureMarker() throws IOException {
      if (deleteMarker.exists()) {
        DeleteJournal journal = readDeleteJournal(deleteMarker);
        if (!journal.valid()) {
          throw new IOException("Player data deletion marker is invalid and was preserved");
        }
        if (journal.revision() == revision) {
          return;
        }
      }
      if (successor == null) {
        writeDeleteMarker(deleteMarker, revision);
      } else {
        writeDeleteSaveJournal(deleteMarker, revision, successor.json());
      }
    }

    private void persistStorage() throws IOException {
      Files.deleteIfExists(localFile.toPath());
      Files.deleteIfExists(recoveryFile.toPath());
      if (successor != null) {
        try {
          successor.target().persist(uuid, successor.json());
        } catch (Exception error) {
          throw new IOException("Failed to persist player data after durable deletion", error);
        }
      }
    }

    private void clearMarker() throws IOException {
      if (!deleteMarkerIfOwned(deleteMarker, revision)) {
        throw new IOException("Player data deletion marker revision changed before completion");
      }
    }
  }

  /** What the queue needs from the running server. */
  public interface Host {
    /** The active SQL manager, or null when none is running. */
    SQLManager sqlManager();

    void fenceLost(UUID playerId, UUID ownerToken, long epoch);
  }
}

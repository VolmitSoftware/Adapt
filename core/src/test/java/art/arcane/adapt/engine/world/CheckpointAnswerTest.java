package art.arcane.adapt.engine.world;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.util.common.io.SQLManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Every checkpoint ends, succeeds only once its text is stored, and answers while the queue holds no lock. */
class CheckpointAnswerTest extends AdaptTestBase {
  private final UUID playerId = UUID.randomUUID();
  private final UUID owner = UUID.randomUUID();
  private final QueuedExecutor executor = new QueuedExecutor();
  private final List<Boolean> answeredUnderLock = new ArrayList<>();
  private final List<String> storedInSql = new ArrayList<>();
  private AdaptConfig.SqlSettings sql;
  private SQLManager database;
  private MockedStatic<AdaptConfig> configured;
  private PlayerDataPersistenceQueue queue;
  private File target;
  private long generation;

  @BeforeEach
  void openQueue() {
    target = new File(dataFolder, "answers.json");
    generation = PlayerDataPurgeGuard.generation(playerId);
    queue = new PlayerDataPersistenceQueue(new TestPersistenceHost(), executor);
    AdaptConfig config = mock(AdaptConfig.class);
    sql = mock(AdaptConfig.SqlSettings.class);
    when(config.getSql()).thenReturn(sql);
    configured = mockStatic(AdaptConfig.class);
    configured.when(AdaptConfig::get).thenReturn(config);
  }

  @AfterEach
  void closeConfig() {
    configured.close();
    PlayerDataPurgeGuard.clear(playerId);
  }

  @Test
  void aCheckpointQueuedByTheAnswerToTheOneBeingReplacedIsKept() throws Exception {
    AtomicReference<CompletableFuture<Void>> third = new AtomicReference<>();
    CompletableFuture<Void> first = watched(local("first"));
    first.whenComplete((ignored, failure) -> third.set(watched(local("third"))));

    CompletableFuture<Void> second = local("second");

    assertThat(first).isCompletedExceptionally();
    assertThat(second).isCompletedExceptionally();
    assertThat(third.get()).isNotDone();
    executor.runAll();
    assertThat(third.get()).isCompleted();
    assertThat(Files.readString(target.toPath())).isEqualTo("third");
    assertThat(queue.pendingCount()).isZero();
    assertThat(answeredUnderLock).containsExactly(false, false);
  }

  @Test
  void aSqlCheckpointQueuedByTheAnswerToTheOneBeingReplacedIsKept() {
    useDatabase(SQLManager.FencedWriteStatus.COMMITTED);
    AtomicReference<CompletableFuture<Void>> third = new AtomicReference<>();
    CompletableFuture<Void> first = watched(fenced(1L, 1L));
    first.whenComplete((ignored, failure) -> third.set(watched(fenced(1L, 3L))));

    CompletableFuture<Void> second = fenced(1L, 2L);

    assertThat(first).isCompletedExceptionally();
    assertThat(second).isCompletedExceptionally();
    assertThat(third.get()).isNotDone();
    executor.runAll();
    assertThat(third.get()).isCompleted();
    assertThat(storedInSql).containsExactly("1/3");
    assertThat(queue.pendingCount()).isZero();
    assertThat(answeredUnderLock).containsExactly(false, false);
  }

  @Test
  void everyDatabaseAnswerReachesTheCheckpointOutsideTheLocks() {
    long epoch = 0L;
    for (SQLManager.FencedWriteStatus answer : SQLManager.FencedWriteStatus.values()) {
      useDatabase(answer);
      answeredUnderLock.clear();
      CompletableFuture<Void> checkpoint = watched(fenced(++epoch, 1L));

      executor.runAll();

      boolean stored = answer == SQLManager.FencedWriteStatus.COMMITTED
          || answer == SQLManager.FencedWriteStatus.ALREADY_COMMITTED;
      assertThat(checkpoint).as(answer.name()).isDone();
      assertThat(checkpoint.isCompletedExceptionally()).as(answer.name()).isEqualTo(!stored);
      assertThat(answeredUnderLock).as(answer.name()).containsExactly(false);
    }
  }

  @Test
  void aCheckpointQueuedByADatabaseAnswerIsStoredToo() {
    useDatabase(SQLManager.FencedWriteStatus.COMMITTED);
    AtomicReference<CompletableFuture<Void>> next = new AtomicReference<>();
    fenced(1L, 1L).whenComplete((ignored, failure) -> next.set(fenced(1L, 2L)));

    executor.runAll();

    assertThat(next.get()).isCompleted();
    assertThat(storedInSql).containsExactly("1/1", "1/2");
    assertThat(queue.pendingCount()).isZero();
  }

  @Test
  void aDiscardOrPurgeAnswersOutsideTheLocks() {
    watched(local("purged"));
    queue.queueDelete(playerId, target);
    executor.runAll();

    useDatabase(SQLManager.FencedWriteStatus.COMMITTED);
    watched(fenced(1L, 1L));
    queue.discardPredecessorSaves(playerId, owner, 1L);

    assertThat(answeredUnderLock).containsExactly(false, false);
  }

  @Test
  void shutdownAnswersALocalCheckpointOnceItsFileIsWritten() throws Exception {
    AtomicReference<Boolean> writtenBeforeTheAnswer = new AtomicReference<>();
    CompletableFuture<Void> checkpoint = watched(local("last state"));
    checkpoint.whenComplete((ignored, failure) -> writtenBeforeTheAnswer.set(target.exists()));

    queue.flushAndShutdown(0L);

    assertThat(checkpoint).isCompleted();
    assertThat(writtenBeforeTheAnswer).hasValue(true);
    assertThat(Files.readString(target.toPath())).isEqualTo("last state");
    assertThat(answeredUnderLock).containsExactly(false);
  }

  @Test
  void shutdownStoresACheckpointWhoseRetryNeverRan() throws Exception {
    queue = new PlayerDataPersistenceQueue(new TestPersistenceHost(), executor, (task, delayMillis) -> {
    });
    AtomicInteger attempts = new AtomicInteger();
    CompletableFuture<Void> checkpoint = watched(queue.checkpoint(playerId, ProfileSnapshot.deferred(() -> {
      if (attempts.incrementAndGet() == 1) {
        throw new IllegalStateException("first attempt fails");
      }
      return "recovered";
    }), target, generation));
    executor.runAll();
    assertThat(checkpoint).isNotDone();

    queue.flushAndShutdown(0L);

    assertThat(checkpoint).isCompleted();
    assertThat(Files.readString(target.toPath())).isEqualTo("recovered");
    assertThat(answeredUnderLock).containsExactly(false);
  }

  @Test
  void shutdownBeforeTheSqlBatchKeepsTheTextButFailsTheCheckpoint() {
    useDatabase(SQLManager.FencedWriteStatus.COMMITTED);
    CompletableFuture<Void> checkpoint = watched(fenced(1L, 1L));

    queue.flushAndShutdown(0L);

    assertThat(checkpoint).isCompletedExceptionally();
    assertThat(PlayerDataPersistenceQueue.readSqlRecovery(
        PlayerDataPersistenceQueue.sqlRecoveryFile(target)).snapshot().json()).isEqualTo("1/1");
    verify(database, never()).updateFencedDataBatch(any());
    assertThat(queue.pendingCount()).isZero();
    assertThat(answeredUnderLock).containsExactly(false);
  }

  @Test
  void shutdownFailsACheckpointItCannotWrite() throws Exception {
    File notADirectory = new File(dataFolder, "blocked");
    Files.writeString(notADirectory.toPath(), "in the way");
    CompletableFuture<Void> checkpoint = watched(queue.checkpoint(
        playerId, ProfileSnapshot.of("lost"), new File(notADirectory, "player.json"), generation));

    queue.flushAndShutdown(0L);

    assertThat(checkpoint).isCompletedExceptionally();
    assertThat(queue.hasPendingSave(playerId)).isTrue();
    assertThat(answeredUnderLock).containsExactly(false);
  }

  @Test
  void shutdownNeitherStoresNorAcknowledgesAPurgedPlayer() {
    CompletableFuture<Void> checkpoint = watched(local("purged"));
    PlayerDataPurgeGuard.mark(playerId);

    queue.flushAndShutdown(0L);

    assertThat(checkpoint).isCompletedExceptionally();
    assertThat(target).doesNotExist();
    assertThat(queue.pendingCount()).isZero();
    assertThat(answeredUnderLock).containsExactly(false);
  }

  @Test
  void shutdownFailsACheckpointWhileTheStoreIsStillBusy() {
    queue = new PlayerDataPersistenceQueue(new TestPersistenceHost(), mock(ExecutorService.class));
    CompletableFuture<Void> checkpoint = watched(local("unknown"));

    queue.flushAndShutdown(0L);

    assertThat(checkpoint).isCompletedExceptionally();
    assertThat(target).doesNotExist();
    assertThat(answeredUnderLock).containsExactly(false);
  }

  private CompletableFuture<Void> local(String text) {
    return queue.checkpoint(playerId, ProfileSnapshot.of(text), target, generation);
  }

  private CompletableFuture<Void> fenced(long epoch, long sequence) {
    return queue.checkpoint(new FencedPlayerSnapshot(playerId, owner, epoch, sequence, epoch + "/" + sequence),
        target, generation);
  }

  private void useDatabase(SQLManager.FencedWriteStatus answer) {
    when(sql.usesDatabase()).thenReturn(true);
    database = mock(SQLManager.class);
    when(core.getSqlManager()).thenReturn(database);
    when(database.updateFencedDataBatch(any())).thenAnswer(call -> {
      List<SQLManager.FencedDataUpdate> updates = call.getArgument(0);
      List<SQLManager.FencedWriteResult> results = new ArrayList<>();
      for (SQLManager.FencedDataUpdate update : updates) {
        storedInSql.add(update.data());
        results.add(new SQLManager.FencedWriteResult(update.uuid(), update.sequence(), answer));
      }
      return results;
    });
  }

  private CompletableFuture<Void> watched(CompletableFuture<Void> checkpoint) {
    checkpoint.whenComplete((ignored, failure) -> answeredUnderLock.add(holdsAQueueLock()));
    return checkpoint;
  }

  private boolean holdsAQueueLock() {
    try {
      Field lifecycle = PlayerDataPersistenceQueue.class.getDeclaredField("lifecycleLock");
      Field operations = PlayerDataPersistenceQueue.class.getDeclaredField("DELETE_OPERATION_LOCKS");
      lifecycle.setAccessible(true);
      operations.setAccessible(true);
      boolean held = Thread.holdsLock(lifecycle.get(queue));
      for (Object lock : (Object[]) operations.get(null)) {
        held |= Thread.holdsLock(lock);
      }
      return held;
    } catch (ReflectiveOperationException missing) {
      throw new AssertionError(missing);
    }
  }
}

package art.arcane.adapt.engine.world;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.content.golem.GolemRoster;
import art.arcane.adapt.engine.addon.GolemData;
import art.arcane.adapt.engine.advancement.AdvancementManager;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.util.common.io.SQLManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Saves whose text is not written yet. An encoder that queues or purges stands for what the player thread does while
 * the persistence thread is still writing an older text.
 */
class DeferredProfileSaveTest extends AdaptTestBase {
  private static final String MINING = "adapt:mining";

  private final UUID playerId = UUID.randomUUID();
  private final QueuedExecutor executor = new QueuedExecutor();
  private final AtomicInteger encoded = new AtomicInteger();
  private AdaptConfig.SqlSettings sql;
  private MockedStatic<AdaptConfig> configured;
  private PlayerDataPersistenceQueue queue;
  private File target;
  private long generation;

  @BeforeEach
  void openQueue() {
    GolemData.declare();
    target = new File(dataFolder, "deferred.json");
    generation = PlayerDataPurgeGuard.generation(playerId);
    queue = new PlayerDataPersistenceQueue(new TestPersistenceHost(), executor);
    when(core.getPlayerDataPersistenceQueue()).thenReturn(queue);
    when(core.getAdvancementManager()).thenReturn(mock(AdvancementManager.class));
    AdaptConfig config = mock(AdaptConfig.class);
    sql = mock(AdaptConfig.SqlSettings.class);
    when(config.getSql()).thenReturn(sql);
    configured = mockStatic(AdaptConfig.class);
    configured.when(AdaptConfig::get).thenReturn(config);
  }

  @AfterEach
  void closeConfig() {
    configured.close();
  }

  @Test
  void aQuickRejoinReadsTheQuitAndTheNewSessionsCheckpointIsWhatStays() throws Exception {
    AdaptPlayer first = new AdaptPlayer(player(), (PlayerData) null);
    PlayerSkillLine mining = new PlayerSkillLine();
    mining.setLine(MINING);
    mining.setXp(10D);
    first.getData().getSkillLines().put(MINING, mining);
    first.getData().section(GolemRoster.section()).setServantChannel("RED");
    first.saveNow();
    mining.setPooledXp(5D);
    first.getData().section(GolemRoster.section()).setServantChannel("LIME");
    first.unregister();

    AdaptPlayer second = new AdaptPlayer(player(), (PlayerData) null);
    assertThat(miningXp(second.getData())).isEqualTo(15D);
    assertThat(second.getData().section(GolemRoster.section()).servantChannel()).contains("LIME");

    second.getData().getSkillLines().get(MINING).setXp(20D);
    CompletableFuture<Void> checkpoint = second.checkpoint();
    second.getData().getSkillLines().get(MINING).setXp(30D);
    mining.setXp(500D);
    first.saveNow();
    assertThat(checkpoint).isNotDone();
    executor.runAll();

    assertThat(checkpoint).isCompleted();
    assertThat(queue.pendingCount()).isZero();
    PlayerData stored = PlayerData.fromJson(Files.readString(AdaptPlayer.getPlayerDataFile(playerId).toPath()));
    assertThat(miningXp(stored)).isEqualTo(20D);
    assertThat(stored.section(GolemRoster.section()).servantChannel()).contains("LIME");
  }

  @Test
  void aCheckpointReplacedWhileItsTextIsWrittenIsNeitherStoredNorAcknowledged() throws Exception {
    AtomicBoolean olderReachedTheFile = new AtomicBoolean();
    ProfileSnapshot newer = ProfileSnapshot.deferred(() -> {
      olderReachedTheFile.set(target.exists());
      return "newer";
    });
    CompletableFuture<Void> older = queue.checkpoint(playerId, ProfileSnapshot.deferred(() -> {
      queue.queueSave(playerId, newer, target, generation);
      return "older";
    }), target, generation);

    executor.runAll();

    assertThat(older).isCompletedExceptionally();
    assertThat(olderReachedTheFile).isFalse();
    assertThat(Files.readString(target.toPath())).isEqualTo("newer");
    assertThat(queue.pendingCount()).isZero();
  }

  @Test
  void aPurgeWhileTheTextIsWrittenLeavesNoFileAndFailsTheCheckpoint() {
    CompletableFuture<Void> checkpoint = queue.checkpoint(playerId, ProfileSnapshot.deferred(() -> {
      queue.queueDelete(playerId, target);
      return "purged";
    }), target, generation);

    executor.runAll();

    assertThat(checkpoint).isCompletedExceptionally();
    assertThat(target).doesNotExist();
    assertThat(PlayerDataPersistenceQueue.deleteMarkerFile(target)).doesNotExist();
    assertThat(queue.pendingCount()).isZero();
  }

  @Test
  void aBurstWritesOnlyTheTextOfItsNewestSave() throws Exception {
    for (int index = 0; index < 100; index++) {
      queue.queueSave(playerId, counted("save-" + index), target, generation);
    }
    assertThat(encoded).hasValue(0);
    assertThat(queue.pendingCount()).isEqualTo(1);
    assertThat(queue.hasPendingSave(playerId)).isTrue();
    assertThat(encoded).hasValue(0);

    executor.runAll();

    assertThat(encoded).hasValue(1);
    assertThat(Files.readString(target.toPath())).isEqualTo("save-99");
  }

  @Test
  void aRejoinAndTheStoreShareOneText() throws Exception {
    queue.queueSave(playerId, counted("quit"), target, generation);

    assertThat(queue.getPendingSave(playerId)).isEqualTo("quit");
    executor.runAll();

    assertThat(encoded).hasValue(1);
    assertThat(Files.readString(target.toPath())).isEqualTo("quit");
  }

  @Test
  void aBlockedStoreKeepsOneCapturePerPlayer() {
    List<UUID> players = new ArrayList<>();
    for (int index = 0; index < 200; index++) {
      players.add(UUID.randomUUID());
    }
    for (int round = 0; round < 5; round++) {
      for (UUID owner : players) {
        queue.queueSave(owner, counted("round-" + round), new File(dataFolder, owner + ".json"),
            PlayerDataPurgeGuard.generation(owner));
      }
    }
    assertThat(queue.pendingCount()).isEqualTo(200);
    assertThat(encoded).hasValue(0);

    executor.runAll();

    assertThat(encoded).hasValue(200);
    assertThat(queue.pendingCount()).isZero();
  }

  @Test
  void aFailedTextIsRetriedBeforeItsCheckpointCompletes() throws Exception {
    AtomicInteger attempts = new AtomicInteger();
    CompletableFuture<Void> checkpoint = queue.checkpoint(playerId, ProfileSnapshot.deferred(() -> {
      if (attempts.incrementAndGet() == 1) {
        throw new IllegalStateException("first attempt fails");
      }
      return "recovered";
    }), target, generation);

    executor.runAll();

    assertThat(attempts).hasValue(2);
    assertThat(checkpoint).isCompleted();
    assertThat(Files.readString(target.toPath())).isEqualTo("recovered");
  }

  @Test
  void shutdownStoresACaptureNobodyHasWrittenYet() throws Exception {
    queue.queueSave(playerId, counted("last state"), target, generation);

    queue.flushAndShutdown(0L);

    assertThat(encoded).hasValue(1);
    assertThat(Files.readString(target.toPath())).isEqualTo("last state");
    assertThat(queue.pendingCount()).isZero();
  }

  @Test
  void sqlWritesTheTextOfTheNewestSequenceOnly() {
    List<SQLManager.FencedDataUpdate> stored = recordSqlWrites();
    UUID owner = UUID.randomUUID();
    for (long sequence = 1L; sequence <= 20L; sequence++) {
      queue.queueSave(fenced(owner, 3L, sequence), target, generation);
    }
    queue.queueSave(fenced(owner, 3L, 7L), target, generation);
    queue.queueSave(fenced(UUID.randomUUID(), 2L, 50L), target, generation);
    assertThat(encoded).hasValue(0);

    executor.runAll();

    assertThat(encoded).hasValue(1);
    assertThat(stored).hasSize(1);
    assertThat(stored.getFirst().sequence()).isEqualTo(20L);
    assertThat(stored.getFirst().data()).isEqualTo("3/20");
    assertThat(queue.pendingCount()).isZero();
  }

  @Test
  void aCheckpointOfALostFenceFailsWithoutWritingItsText() {
    List<SQLManager.FencedDataUpdate> stored = recordSqlWrites();
    CompletableFuture<Void> replaced = queue.checkpoint(fenced(UUID.randomUUID(), 3L, 1L), target, generation);
    queue.discardFencedSaves(playerId, UUID.randomUUID(), 4L);
    assertThat(replaced).isCompletedExceptionally();

    CompletableFuture<Void> reset = queue.checkpoint(fenced(UUID.randomUUID(), 3L, 1L), target, generation);
    queue.discardFencedSavesBefore(playerId, 4L);
    assertThat(reset).isCompletedExceptionally();

    executor.runAll();

    assertThat(encoded).hasValue(0);
    assertThat(stored).isEmpty();
    assertThat(queue.pendingCount()).isZero();
  }

  @Test
  void aCheckpointDiscardedWhileItsTextIsWrittenFailsWhateverTheDatabaseAnswers() {
    for (SQLManager.FencedWriteStatus answer : SQLManager.FencedWriteStatus.values()) {
      for (int method = 0; method < 3; method++) {
        int discard = method;
        recordSqlWrites(answer);
        UUID owner = UUID.randomUUID();
        CompletableFuture<Void> checkpoint = queue.checkpoint(new FencedPlayerSnapshot(playerId, owner, 3L, 1L,
            ProfileSnapshot.deferred(() -> {
              switch (discard) {
                case 0 -> queue.discardPredecessorSaves(playerId, owner, 3L);
                case 1 -> queue.discardFencedSaves(playerId, UUID.randomUUID(), 4L);
                default -> queue.discardFencedSavesBefore(playerId, 4L);
              }
              return "stale";
            })), target, generation);

        executor.runAll();

        assertThat(checkpoint).as(answer + " after discard " + discard).isCompletedExceptionally();
        assertThat(queue.pendingCount()).isZero();
        assertThat(PlayerDataPersistenceQueue.sqlRecoveryFile(target)).doesNotExist();
      }
    }
  }

  @Test
  void aCheckpointAdoptedDuringTheDatabaseCallFailsWhateverItAnswers() {
    for (SQLManager.FencedWriteStatus answer : SQLManager.FencedWriteStatus.values()) {
      UUID owner = UUID.randomUUID();
      recordSqlWrites(answer, () -> queue.discardPredecessorSaves(playerId, owner, 3L));
      CompletableFuture<Void> checkpoint = queue.checkpoint(fenced(owner, 3L, 1L), target, generation);

      executor.runAll();

      assertThat(checkpoint).as(answer.name()).isCompletedExceptionally();
      assertThat(queue.pendingCount()).isZero();
      assertThat(PlayerDataPersistenceQueue.sqlRecoveryFile(target)).doesNotExist();
    }
  }

  @Test
  void aPlayersOwnCheckpointFailsWhenAPurgeRemovesIt() {
    AdaptPlayer adaptPlayer = new AdaptPlayer(player(), (PlayerData) null);
    CompletableFuture<Void> checkpoint = adaptPlayer.checkpoint();
    assertThat(checkpoint).isNotDone();

    queue.queueDelete(playerId, AdaptPlayer.getPlayerDataFile(playerId));

    assertThat(checkpoint).isCompletedExceptionally();
  }

  @Test
  void aPurgeOrResetFailsTheCheckpointItRemoves() throws Exception {
    CompletableFuture<Void> purged = queue.checkpoint(playerId, counted("purged"), target, generation);
    queue.queueDelete(playerId, target);
    assertThat(purged).isCompletedExceptionally();
    executor.runAll();

    CompletableFuture<Void> reset = queue.checkpoint(playerId, counted("old"), target, generation);
    assertThat(queue.queueReset(playerId, "fresh", target, generation)).isTrue();
    assertThat(reset).isCompletedExceptionally();
    executor.runAll();

    assertThat(encoded).hasValue(0);
    assertThat(Files.readString(target.toPath())).isEqualTo("fresh");
    assertThat(queue.pendingCount()).isZero();
  }

  private List<SQLManager.FencedDataUpdate> recordSqlWrites() {
    return recordSqlWrites(SQLManager.FencedWriteStatus.COMMITTED);
  }

  private List<SQLManager.FencedDataUpdate> recordSqlWrites(SQLManager.FencedWriteStatus answer) {
    return recordSqlWrites(answer, () -> {
    });
  }

  private List<SQLManager.FencedDataUpdate> recordSqlWrites(SQLManager.FencedWriteStatus answer, Runnable duringCall) {
    when(sql.usesDatabase()).thenReturn(true);
    SQLManager manager = mock(SQLManager.class);
    when(core.getSqlManager()).thenReturn(manager);
    List<SQLManager.FencedDataUpdate> stored = new ArrayList<>();
    when(manager.updateFencedDataBatch(any())).thenAnswer(call -> {
      List<SQLManager.FencedDataUpdate> updates = call.getArgument(0);
      stored.addAll(updates);
      duringCall.run();
      List<SQLManager.FencedWriteResult> results = new ArrayList<>();
      for (SQLManager.FencedDataUpdate update : updates) {
        results.add(new SQLManager.FencedWriteResult(
            update.uuid(), update.sequence(), answer));
      }
      return results;
    });
    return stored;
  }

  private FencedPlayerSnapshot fenced(UUID owner, long epoch, long sequence) {
    return new FencedPlayerSnapshot(playerId, owner, epoch, sequence, counted(epoch + "/" + sequence));
  }

  private ProfileSnapshot counted(String json) {
    return ProfileSnapshot.deferred(() -> {
      encoded.incrementAndGet();
      return json;
    });
  }

  private PlayerRef player() {
    PlayerRef player = mock(PlayerRef.class);
    when(player.uuid()).thenReturn(playerId);
    return player;
  }

  private static double miningXp(PlayerData data) {
    return data.getSkillLines().get(MINING).getXp();
  }
}

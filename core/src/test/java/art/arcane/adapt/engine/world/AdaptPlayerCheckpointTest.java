package art.arcane.adapt.engine.world;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.engine.advancement.AdvancementManager;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.io.File;
import java.nio.file.Files;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class AdaptPlayerCheckpointTest extends AdaptTestBase {
  @Test
  void aLaterSaveOfThePlayerAcknowledgesItsPendingCheckpoint() throws Exception {
    UUID playerId = UUID.randomUUID();
    QueuedExecutor executor = new QueuedExecutor();
    PlayerDataPersistenceQueue queue = new PlayerDataPersistenceQueue(new TestPersistenceHost(), executor);
    when(core.getPlayerDataPersistenceQueue()).thenReturn(queue);
    when(core.getAdvancementManager()).thenReturn(mock(AdvancementManager.class));
    AdaptConfig config = localConfig();

    try (MockedStatic<AdaptConfig> configured = mockStatic(AdaptConfig.class)) {
      configured.when(AdaptConfig::get).thenReturn(config);
      AdaptPlayer adaptPlayer = new AdaptPlayer(player(playerId), new PlayerData());

      CompletableFuture<Void> checkpoint = adaptPlayer.checkpoint();
      adaptPlayer.getData().setWisdom(7L);
      adaptPlayer.saveNow();

      assertThat(checkpoint).isNotDone();
      executor.runAll();
      assertThat(checkpoint).isCompleted();
      String stored = Files.readString(AdaptPlayer.getPlayerDataFile(playerId).toPath());
      assertThat(PlayerData.fromJson(stored).getWisdom()).isEqualTo(7L);
    }
  }

  @Test
  void aWriteThePlayerDidNotMakeStillFailsItsCheckpoint() {
    UUID playerId = UUID.randomUUID();
    QueuedExecutor executor = new QueuedExecutor();
    PlayerDataPersistenceQueue queue = new PlayerDataPersistenceQueue(new TestPersistenceHost(), executor);
    when(core.getPlayerDataPersistenceQueue()).thenReturn(queue);
    when(core.getAdvancementManager()).thenReturn(mock(AdvancementManager.class));
    AdaptConfig config = localConfig();

    try (MockedStatic<AdaptConfig> configured = mockStatic(AdaptConfig.class)) {
      configured.when(AdaptConfig::get).thenReturn(config);
      AdaptPlayer adaptPlayer = new AdaptPlayer(player(playerId), new PlayerData());

      CompletableFuture<Void> checkpoint = adaptPlayer.checkpoint();
      queue.queueSave(playerId, "unrelated state", AdaptPlayer.getPlayerDataFile(playerId));

      assertThat(checkpoint).isCompletedExceptionally();
    }
  }

  @Test
  void anOlderWriteNeverAcknowledgesACheckpointAskedForAfterIt() {
    twoCheckpoints((first, second, olderWrite, newerWrite) -> {
      olderWrite.complete(null);
      assertThat(first).isCompleted();
      assertThat(second).isNotDone();

      newerWrite.completeExceptionally(new IllegalStateException("not stored"));
      assertThat(second).isCompletedExceptionally();
    });
  }

  @Test
  void theNewerWriteAnswersForTheOneItReplaced() {
    twoCheckpoints((first, second, olderWrite, newerWrite) -> {
      olderWrite.completeExceptionally(new IllegalStateException("superseded"));
      assertThat(first).isNotDone();

      newerWrite.complete(null);
      assertThat(first).isCompleted();
      assertThat(second).isCompleted();
    });
  }

  @Test
  void aRefusedNewerWriteLeavesTheOlderCheckpointToItsOwnWrite() {
    twoCheckpoints((first, second, olderWrite, newerWrite) -> {
      newerWrite.completeExceptionally(new IllegalStateException("refused"));
      assertThat(second).isCompletedExceptionally();
      assertThat(first).isNotDone();

      olderWrite.complete(null);
      assertThat(first).isCompleted();
    });
  }

  private void twoCheckpoints(CheckpointScenario scenario) {
    UUID playerId = UUID.randomUUID();
    CompletableFuture<Void> olderWrite = new CompletableFuture<>();
    CompletableFuture<Void> newerWrite = new CompletableFuture<>();
    PlayerDataPersistenceQueue queue = mock(PlayerDataPersistenceQueue.class);
    when(queue.checkpoint(eq(playerId), any(ProfileSnapshot.class), any(File.class), anyLong()))
        .thenReturn(olderWrite, newerWrite);
    when(core.getPlayerDataPersistenceQueue()).thenReturn(queue);
    when(core.getAdvancementManager()).thenReturn(mock(AdvancementManager.class));
    AdaptConfig config = localConfig();

    try (MockedStatic<AdaptConfig> configured = mockStatic(AdaptConfig.class)) {
      configured.when(AdaptConfig::get).thenReturn(config);
      AdaptPlayer adaptPlayer = new AdaptPlayer(player(playerId), new PlayerData());
      scenario.run(adaptPlayer.checkpoint(), adaptPlayer.checkpoint(), olderWrite, newerWrite);
    }
  }

  @FunctionalInterface
  private interface CheckpointScenario {
    void run(CompletableFuture<Void> first, CompletableFuture<Void> second, CompletableFuture<Void> olderWrite,
             CompletableFuture<Void> newerWrite);
  }

  private static PlayerRef player(UUID playerId) {
    PlayerRef player = mock(PlayerRef.class);
    when(player.uuid()).thenReturn(playerId);
    return player;
  }

  private static AdaptConfig localConfig() {
    AdaptConfig config = mock(AdaptConfig.class);
    AdaptConfig.SqlSettings sqlSettings = mock(AdaptConfig.SqlSettings.class);
    when(config.getSql()).thenReturn(sqlSettings);
    when(sqlSettings.usesDatabase()).thenReturn(false);
    return config;
  }
}

package art.arcane.adapt.engine.world;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.world.AdaptServer.PlayerDataResetResult;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.io.SQLManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** A reset discards a waiting checkpoint, whose callback may save again. That save must never store the old profile. */
class CheckpointResetTest {
  private static final AdaptConfig.SqlSettings.Mode SQLITE = AdaptConfig.SqlSettings.Mode.SQLITE;
  private static final AdaptConfig.SqlSettings.Mode JSON = AdaptConfig.SqlSettings.Mode.JSON;
  private static final long OLD_WISDOM = 42L;

  @TempDir
  Path data;

  private final CountDownLatch release = new CountDownLatch(1);
  private TestPlatform platform;
  private TestAdapt adapt;
  private AdaptServer server;
  private PlayerDataPersistenceQueue queue;
  private AdaptPlayer player;
  private UUID playerId;

  @AfterEach
  void stop() {
    release.countDown();
    if (adapt != null) {
      adapt.close();
      assertThat(adapt.handlerFailures()).isEmpty();
    }
  }

  @Test
  void aLocalResetJournalsOnlyTheNewProfile() throws Exception {
    join(JSON);
    holdTheStore();
    CompletableFuture<Void> checkpoint = player.checkpoint();
    checkpoint.whenComplete((ignored, failure) -> player.saveNow());

    CompletableFuture<PlayerDataResetResult> reset = server.resetPlayerData(playerId);
    adapt.awaitTicks(reset::isDone, 10_000L);

    assertThat(reset.join()).isEqualTo(PlayerDataResetResult.LIVE);
    assertThat(checkpoint).isCompletedExceptionally();
    PlayerDataPersistenceQueue.DeleteJournal journal = PlayerDataPersistenceQueue.readDeleteJournal(
        PlayerDataPersistenceQueue.deleteMarkerFile(AdaptPlayer.getPlayerDataFile(playerId)));
    assertThat(journal.hasSuccessor()).isTrue();
    assertThat(PlayerData.fromJson(journal.successorJson()).getWisdom()).isZero();

    release.countDown();
    awaitStored();
    assertThat(AdaptPlayer.loadPlayerData(playerId).getWisdom()).isZero();
    assertTheLivePlayerStillSaves();
  }

  @Test
  void aRefusedLocalResetLeavesTheOldProfileSavable() throws Exception {
    join(JSON);
    File marker = PlayerDataPersistenceQueue.deleteMarkerFile(AdaptPlayer.getPlayerDataFile(playerId));
    Files.createDirectories(marker.toPath().getParent());
    Files.writeString(marker.toPath(), "not a journal");
    assertThat(PlayerDataPersistenceQueue.readDeleteJournal(marker).valid()).isFalse();

    CompletableFuture<PlayerDataResetResult> reset = server.resetPlayerData(playerId);
    adapt.awaitTicks(reset::isDone, 10_000L);
    Files.delete(marker.toPath());

    assertThat(reset.join()).isEqualTo(PlayerDataResetResult.DISPATCH_REJECTED);
    assertThat(player.getData().getWisdom()).isEqualTo(OLD_WISDOM);
    player.checkpoint().get(10L, TimeUnit.SECONDS);
    awaitStored();
    assertThat(AdaptPlayer.loadPlayerData(playerId).getWisdom()).isEqualTo(OLD_WISDOM);
  }

  @Test
  void aSqlPurgeOfAPlayerWhoCameBackNeverQueuesTheOldProfileUnderTheNewFence() throws Exception {
    join(SQLITE);
    holdTheStore();
    CompletableFuture<Void> checkpoint = player.checkpoint();
    checkpoint.whenComplete((ignored, failure) -> player.saveNow());
    SQLManager.SqlToken token = adapt.core().getSqlManager().purgeFencedData(playerId).newToken();

    CompletableFuture<PlayerDataResetResult> reset = new CompletableFuture<>();
    Method complete = AdaptServer.class.getDeclaredMethod(
        "scheduleFencedPurgeCompletion", UUID.class, SQLManager.SqlToken.class, CompletableFuture.class);
    complete.setAccessible(true);
    complete.invoke(server, playerId, token, reset);
    adapt.awaitTicks(reset::isDone, 10_000L);

    assertThat(reset.join()).isEqualTo(PlayerDataResetResult.LIVE);
    assertThat(checkpoint).isCompletedExceptionally();
    FencedPlayerSnapshot queued = queue.getPendingFencedSnapshot(playerId);
    assertThat(queued).isNotNull();
    assertThat(queued.belongsTo(token.ownerToken(), token.epoch())).isTrue();
    assertThat(PlayerData.fromJson(queued.json()).getWisdom()).isZero();

    release.countDown();
    awaitStored();
    assertThat(AdaptPlayer.loadPlayerData(playerId).getWisdom()).isZero();
    assertTheLivePlayerStillSaves();
  }

  @Test
  void aSqlResetOfALivePlayerLeavesThemSavable() throws Exception {
    join(SQLITE);
    player.checkpoint().get(10L, TimeUnit.SECONDS);
    platform.scheduler().advance(200);
    awaitStored();

    CompletableFuture<PlayerDataResetResult> reset = server.resetPlayerData(playerId);
    adapt.awaitTicks(reset::isDone, 10_000L);

    assertThat(reset.join()).isEqualTo(PlayerDataResetResult.LIVE);
    awaitStored();
    assertThat(AdaptPlayer.loadPlayerData(playerId).getWisdom()).isZero();
    assertTheLivePlayerStillSaves();
  }

  private void join(AdaptConfig.SqlSettings.Mode store) {
    platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.startPersistent(platform, store, List.of(SkillChronos.class));
    server = adapt.core().getAdaptServer();
    queue = adapt.core().getPlayerDataPersistenceQueue();
    FakePlayer joined = platform.player("Resetter", 0.5D, 61D, 0.5D);
    playerId = joined.uuid();
    player = adapt.join(joined);
    player.getData().setWisdom(OLD_WISDOM);
  }

  /** Keeps the persistence thread busy with another player's text, so nothing else is stored until the release. */
  private void holdTheStore() throws InterruptedException {
    CountDownLatch held = new CountDownLatch(1);
    UUID other = UUID.randomUUID();
    ProfileSnapshot blocking = ProfileSnapshot.deferred(() -> {
      held.countDown();
      try {
        release.await(30L, TimeUnit.SECONDS);
      } catch (InterruptedException interrupted) {
        Thread.currentThread().interrupt();
      }
      return "{}";
    });
    File file = data.resolve("held.json").toFile();
    if (AdaptConfig.get().getSql().usesDatabase()) {
      queue.queueSave(new FencedPlayerSnapshot(other, UUID.randomUUID(), 1L, 1L, blocking), file,
          PlayerDataPurgeGuard.generation(other));
    } else {
      queue.queueSave(other, blocking, file, PlayerDataPurgeGuard.generation(other));
    }
    assertThat(held.await(10L, TimeUnit.SECONDS)).isTrue();
  }

  private void assertTheLivePlayerStillSaves() throws Exception {
    assertThat(player.isRuntimeReady()).isTrue();
    assertThat(player.getData().getWisdom()).isZero();
    player.getData().setWisdom(3L);
    player.checkpoint().get(10L, TimeUnit.SECONDS);
    awaitStored();
    assertThat(AdaptPlayer.loadPlayerData(playerId).getWisdom()).isEqualTo(3L);
  }

  private void awaitStored() throws InterruptedException {
    long deadline = System.currentTimeMillis() + 10_000L;
    while (queue.pendingCount() > 0) {
      assertThat(System.currentTimeMillis()).as("saves still pending").isLessThan(deadline);
      Thread.sleep(10L);
    }
  }
}

package art.arcane.adapt.engine.world;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.SchedulerForwarding;
import art.arcane.adapt.engine.advancement.AdvancementManager;
import art.arcane.adapt.engine.potion.AdaptPotionRegistry;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.util.common.scheduling.Tasks;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdaptServerFoliaOwnershipTest extends AdaptTestBase {
  @AfterEach
  void clearPotionState() {
    AdaptPotionRegistry.reset();
  }

  @Test
  void retiredWrapperRetentionUsesMembershipWithoutReadingTheEntity() {
    UUID playerId = UUID.randomUUID();
    PlayerRef player = mock(PlayerRef.class);
    when(player.uuid()).thenReturn(playerId);
    when(core.getAdvancementManager()).thenReturn(mock(AdvancementManager.class));
    AdaptConfig config = mock(AdaptConfig.class);
    AdaptConfig.SqlSettings sqlSettings = mock(AdaptConfig.SqlSettings.class);
    when(config.getSql()).thenReturn(sqlSettings);
    when(sqlSettings.usesDatabase()).thenReturn(false);
    AdaptPlayer adaptPlayer;
    try (MockedStatic<AdaptConfig> configured = mockStatic(AdaptConfig.class)) {
      configured.when(AdaptConfig::get).thenReturn(config);
      adaptPlayer = new AdaptPlayer(player, new PlayerData());
    }
    long onlineAt = 10_000L;

    assertThat(adaptPlayer.shouldUnload(onlineAt, true)).isFalse();
    assertThat(adaptPlayer.shouldUnload(onlineAt + 60_001L, false)).isFalse();
    assertThat(AdaptPlayer.retiredRetentionExpired(onlineAt, onlineAt + 60_000L)).isFalse();
    assertThat(AdaptPlayer.retiredRetentionExpired(onlineAt, onlineAt + 60_001L)).isTrue();
    verify(player, never()).isOnline();
  }

  @Test
  void offOwnerPotionRetentionDefersPlayerReadsToTheEntityScheduler() {
    UUID playerId = UUID.randomUUID();
    PlayerRef player = mock(PlayerRef.class);
    AtomicBoolean entityThread = new AtomicBoolean();
    AtomicReference<Runnable> scheduled = new AtomicReference<>();
    when(player.uuid()).thenReturn(playerId);

    try (MockedStatic<Tasks> scheduling = SchedulerForwarding.mockTasks()) {
      scheduling.when(() -> Tasks.isOwnedByCurrentRegion(same(player))).thenReturn(false);
      scheduling.when(() -> Tasks.runEntity(same(player), any(Runnable.class), any(Runnable.class)))
          .thenAnswer(invocation -> {
            scheduled.set(invocation.getArgument(1));
            return true;
          });

      CompletableFuture<Boolean> completion = AdaptServer.runOwnedPotionRetention(
          playerId, player, () -> assertThat(entityThread.get()).isTrue());

      assertThat(completion.isDone()).isFalse();
      assertThat(scheduled.get()).isNotNull();
      entityThread.set(true);
      scheduled.get().run();
      entityThread.set(false);

      assertThat(completion.getNow(false)).isTrue();
    }
  }

  @Test
  void retiredEntityCompletesPotionRetentionWithoutWaitingForTimeout() {
    UUID playerId = UUID.randomUUID();
    PlayerRef player = mock(PlayerRef.class);
    Runnable retention = mock(Runnable.class);

    try (MockedStatic<Tasks> scheduling = SchedulerForwarding.mockTasks()) {
      scheduling.when(() -> Tasks.isOwnedByCurrentRegion(same(player))).thenReturn(false);
      scheduling.when(() -> Tasks.runEntity(same(player), any(Runnable.class), any(Runnable.class)))
          .thenAnswer(invocation -> {
            Runnable retired = invocation.getArgument(2);
            retired.run();
            return true;
          });

      CompletableFuture<Boolean> completion = AdaptServer.runOwnedPotionRetention(
          playerId, player, retention);

      assertThat(completion.isDone()).isTrue();
      assertThat(completion.getNow(true)).isFalse();
      verify(retention, never()).run();
    }
  }

  @Test
  void potionRetentionBarrierAggregatesBestEffortFailures() {
    assertThat(AdaptServer.awaitPotionRetention(List.of(), 100L)).isTrue();
    assertThat(AdaptServer.awaitPotionRetention(List.of(
        CompletableFuture.completedFuture(true),
        CompletableFuture.completedFuture(false)
    ), 100L)).isFalse();
  }
}

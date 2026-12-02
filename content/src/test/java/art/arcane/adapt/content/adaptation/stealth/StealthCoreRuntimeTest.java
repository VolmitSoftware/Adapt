package art.arcane.adapt.content.adaptation.stealth;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;

class StealthCoreRuntimeTest {
  @Test
  void coreSpreadsTheSameTotalCostOverThreeTiers() {
    StealthCore.Config config = new StealthCore.Config();

    assertThat(config.maxLevel).isEqualTo(3);
    assertThat(cost(config, 1)).isEqualTo(2);
    assertThat(cost(config, 2)).isEqualTo(2);
    assertThat(cost(config, 3)).isEqualTo(2);
  }

  @Test
  void firstTierUnlocksWithBaseRadiusAndStarterBackstabs() {
    StealthCore.Config config = new StealthCore.Config();
    double[] radiusBonus = new double[3];
    double[] mobBonus = new double[3];
    double[] playerBonus = new double[3];
    for (int level = 1; level <= 3; level++) {
      double tier = StealthCore.tierPercent(level, config.maxLevel);
      radiusBonus[level - 1] = tier * config.radiusFactor;
      mobBonus[level - 1] = config.mobBackstabBase + (tier * config.mobBackstabFactor) - 1D;
      playerBonus[level - 1] = config.playerBackstabBase + (tier * config.playerBackstabFactor) - 1D;
    }

    assertThat(radiusBonus).containsExactly(new double[]{0D, 4D, 8D}, offset(1e-9));
    assertThat(mobBonus).containsExactly(new double[]{0.25D, 0.625D, 1D}, offset(1e-9));
    assertThat(playerBonus).containsExactly(new double[]{0.1D, 0.35D, 0.6D}, offset(1e-9));
    assertThat(StealthCore.tierPercent(0, 3)).isZero();
    assertThat(StealthCore.tierPercent(5, 3)).isEqualTo(1D);
  }

  @Test
  void detectionRequiresLineOfSightAndFacingAtTheConfiguredThreshold() {
    assertThat(StealthCore.canObserverDetect(0.2D, true, 0.2D)).isTrue();
    assertThat(StealthCore.canObserverDetect(0.19D, true, 0.2D)).isFalse();
    assertThat(StealthCore.canObserverDetect(1D, false, 0.2D)).isFalse();
  }

  @Test
  void awarenessIsShutWhenUnseenFullWhenSpottedAndRisesBetween() {
    assertThat(StealthCore.awareness(StealthCore.ThreatLevel.NONE, 1D, 0.2D, 0.2D, 1D, 14D, 15)).isZero();
    assertThat(StealthCore.awareness(StealthCore.ThreatLevel.CAN_DETECT, 0.2D, 0.2D, 0.2D, 14D, 14D, 0)).isEqualTo(1D);

    double edge = StealthCore.awareness(StealthCore.ThreatLevel.ALMOST_DETECT, 0D, 0.2D, 0.2D, 14D, 14D, 0);
    double facing = StealthCore.awareness(StealthCore.ThreatLevel.ALMOST_DETECT, 0.19D, 0.2D, 0.2D, 14D, 14D, 0);
    double close = StealthCore.awareness(StealthCore.ThreatLevel.ALMOST_DETECT, 0.19D, 0.2D, 0.2D, 2D, 14D, 0);
    double lit = StealthCore.awareness(StealthCore.ThreatLevel.ALMOST_DETECT, 0.19D, 0.2D, 0.2D, 2D, 14D, 15);

    assertThat(edge).isGreaterThan(0D);
    assertThat(facing).isGreaterThan(edge);
    assertThat(close).isGreaterThan(facing);
    assertThat(lit).isGreaterThan(close).isLessThan(1D);
  }

  @Test
  void aggregateDetectionFailsClosedUntilACompleteClearSampleExists() {
    assertThat(StealthCore.cachedUndetected(false, true, true, true, false)).isTrue();
    assertThat(StealthCore.cachedUndetected(false, true, true, false, false)).isFalse();
    assertThat(StealthCore.cachedUndetected(false, true, true, true, true)).isFalse();
    assertThat(StealthCore.cachedUndetected(false, false, true, true, false)).isFalse();
    assertThat(StealthCore.cachedUndetected(false, true, false, true, false)).isFalse();
  }

  @Test
  void invisiblePlayerLookedAtStaysUndetected() {
    assertThat(StealthCore.detectedAfterScan(true, true, true)).isFalse();
    assertThat(StealthCore.detectedAfterScan(true, false, false)).isFalse();
    assertThat(StealthCore.detectedAfterScan(false, true, true)).isTrue();
    assertThat(StealthCore.detectedAfterScan(false, false, false)).isTrue();
    assertThat(StealthCore.detectedAfterScan(false, true, false)).isFalse();
    assertThat(StealthCore.cachedUndetected(true, true, true, true, true)).isTrue();
    assertThat(StealthCore.cachedUndetected(true, true, true, false, true)).isTrue();
  }

  @Test
  void invisibilityOrAnActiveDecoyForcesConcealment() {
    assertThat(StealthCore.forcedConcealment(true, false, false, false)).isTrue();
    assertThat(StealthCore.forcedConcealment(false, true, false, false)).isTrue();
    assertThat(StealthCore.forcedConcealment(false, false, true, false)).isTrue();
    assertThat(StealthCore.forcedConcealment(false, false, false, true)).isTrue();
    assertThat(StealthCore.forcedConcealment(false, false, false, false)).isFalse();
  }

  @Test
  void sessionCapacityStopsExactlyAtProductionLimit() {
    StealthSessionCoordinator<String> coordinator = new StealthSessionCoordinator<>(2_048);

    for (int index = 0; index < 2_048; index++) {
      UUID playerId = new UUID(1L, index + 1L);
      assertThat(coordinator.admit(playerId, "session-" + index)).isTrue();
    }

    assertThat(coordinator.admit(new UUID(2L, 1L), "overflow")).isFalse();
    assertThat(coordinator.activeCount()).isEqualTo(2_048);

    Set<String> visited = new HashSet<>();
    for (int tick = 0; tick < 16; tick++) {
      visited.addAll(coordinator.takeRefreshes(128));
    }
    assertThat(visited).hasSize(2_048);
  }

  @Test
  void ownerRefreshQueueVisitsEverySessionFairly() {
    StealthSessionCoordinator<String> coordinator = new StealthSessionCoordinator<>(8);
    for (int index = 0; index < 8; index++) {
      coordinator.admit(new UUID(1L, index + 1L), "session-" + index);
    }

    Set<String> visited = new HashSet<>();
    for (int tick = 0; tick < 4; tick++) {
      List<String> selected = coordinator.takeRefreshes(2);
      assertThat(selected).hasSize(2);
      visited.addAll(selected);
    }

    assertThat(visited).hasSize(8);
    assertThat(coordinator.takeRefreshes(2)).containsExactly("session-0", "session-1");
  }

  @Test
  void scanQueueCoalescesRequestsAndPreservesOrder() {
    StealthSessionCoordinator<String> coordinator = new StealthSessionCoordinator<>(4);
    UUID firstId = new UUID(1L, 1L);
    UUID secondId = new UUID(1L, 2L);
    coordinator.admit(firstId, "first");
    coordinator.admit(secondId, "second");

    assertThat(coordinator.enqueueScan(firstId, "first")).isTrue();
    assertThat(coordinator.enqueueScan(firstId, "first")).isFalse();
    assertThat(coordinator.enqueueScan(secondId, "second")).isTrue();
    assertThat(coordinator.takeScans(1)).containsExactly("first");
    assertThat(coordinator.enqueueScan(firstId, "first")).isTrue();
    assertThat(coordinator.takeScans(2)).containsExactly("second", "first");
  }

  @Test
  void removalPurgesRefreshAndScanWork() {
    StealthSessionCoordinator<String> coordinator = new StealthSessionCoordinator<>(2);
    UUID playerId = new UUID(1L, 1L);
    coordinator.admit(playerId, "session");
    coordinator.enqueueScan(playerId, "session");

    assertThat(coordinator.remove(playerId, "other")).isFalse();
    assertThat(coordinator.remove(playerId, "session")).isTrue();
    assertThat(coordinator.takeRefreshes(2)).isEmpty();
    assertThat(coordinator.takeScans(2)).isEmpty();
  }

  @Test
  void activeScanCapacityCannotBeOversubscribed() {
    StealthCapacityGate capacity = new StealthCapacityGate(2);

    assertThat(capacity.tryAcquire()).isTrue();
    assertThat(capacity.tryAcquire()).isTrue();
    assertThat(capacity.tryAcquire()).isFalse();
    capacity.release();
    assertThat(capacity.tryAcquire()).isTrue();
    assertThat(capacity.activeCount()).isEqualTo(2);
  }

  @Test
  void glowQueuePreservesReplacementCleanupByRuntimeEntityId() {
    StealthCoalescingQueue<String> queue = new StealthCoalescingQueue<>(2);
    UUID viewerId = new UUID(1L, 1L);

    assertThat(queue.offer(new StealthGlowKey(viewerId, 10), "unset-old")).isTrue();
    assertThat(queue.offer(new StealthGlowKey(viewerId, 11), "set-new")).isTrue();
    assertThat(queue.offer(new StealthGlowKey(viewerId, 11), "set-newest")).isTrue();
    assertThat(queue.size()).isEqualTo(2);
    assertThat(queue.take(2)).containsExactly("unset-old", "set-newest");
  }

  @Test
  void aggregateWindowCapsScansAndCandidateHandoffs() {
    AtomicLong clock = new AtomicLong();
    StealthWindowBudget budget = new StealthWindowBudget(2, 3, 2, 50L, clock::get);

    assertThat(budget.tryScanStart(clock.get())).isTrue();
    assertThat(budget.tryScanStart(clock.get())).isTrue();
    assertThat(budget.tryScanStart(clock.get())).isFalse();
    assertThat(budget.tryCandidateHandoff(clock.get())).isTrue();
    assertThat(budget.tryCandidateHandoff(clock.get())).isTrue();
    assertThat(budget.tryCandidateHandoff(clock.get())).isTrue();
    assertThat(budget.tryCandidateHandoff(clock.get())).isFalse();
    assertThat(budget.tryGlowOperation(clock.get())).isTrue();
    assertThat(budget.tryGlowOperation(clock.get())).isTrue();
    assertThat(budget.tryGlowOperation(clock.get())).isFalse();

    clock.set(50L);

    assertThat(budget.tryScanStart(clock.get())).isTrue();
    assertThat(budget.tryCandidateHandoff(clock.get())).isTrue();
    assertThat(budget.tryGlowOperation(clock.get())).isTrue();
  }

  @Test
  void configurationCannotEscapeHardRuntimeClamps() {
    assertThat(StealthCore.clampCandidateLimit(Integer.MAX_VALUE)).isEqualTo(32);
    assertThat(StealthCore.clampCandidateLimit(Integer.MIN_VALUE)).isEqualTo(1);
    assertThat(StealthCore.clampInterval(0L, 100L, 5_000L)).isEqualTo(100L);
    assertThat(StealthCore.clampInterval(Long.MAX_VALUE, 100L, 5_000L)).isEqualTo(5_000L);
    assertThat(StealthCore.clampFinite(Double.NaN, 1D, 24D, 1D)).isEqualTo(1D);
    assertThat(StealthCore.clampFinite(1_000D, 1D, 24D, 1D)).isEqualTo(24D);
  }

  private int cost(StealthCore.Config config, int level) {
    return (int) Math.max(1, config.baseCost + (config.baseCost * level * config.costFactor))
        + (level == 1 ? config.initialCost : 0);
  }
}

package art.arcane.adapt.engine.telemetry;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class AbilityCheckTelemetryTest {
  @BeforeEach
  @AfterEach
  void clearTelemetry() {
    AbilityCheckTelemetry.clear();
  }

  @Test
  void recordsCacheAndUncachedOutcomesWithOneTimestamp() {
    long now = System.currentTimeMillis();

    AbilityCheckTelemetry.recordCacheHit(now);
    AbilityCheckTelemetry.recordUncachedCheck("adapt:agility/wall_jump", now, 2_000L, true);
    AbilityCheckTelemetry.recordUncachedCheck("adapt:agility/wall_jump", now, 4_000L, false);
    AbilityCheckTelemetry.recordExecution("adapt:agility/wall_jump", now, 2_000_000L);
    AbilityCheckTelemetry.recordExecution("adapt:agility/wall_jump", now, 4_000_000L);

    assertThat(AbilityCheckTelemetry.cacheHitsPerMinute(now)).isEqualTo(1L);
    assertThat(AbilityCheckTelemetry.cacheMissesPerMinute(now)).isEqualTo(2L);
    assertThat(AbilityCheckTelemetry.checksPerMinute(now)).isEqualTo(2L);
    assertThat(AbilityCheckTelemetry.successfulChecksPerMinute(now)).isEqualTo(1L);
    assertThat(AbilityCheckTelemetry.averageCheckMicros(now)).isEqualTo(3D);
    assertThat(AbilityCheckTelemetry.abilityIds(now)).containsExactly("adapt:agility/wall_jump");
    AbilityCheckTelemetry.AbilitySnapshot snapshot = AbilityCheckTelemetry.abilitySnapshots(now).get("adapt:agility/wall_jump");
    assertThat(snapshot.executionOps()).isEqualTo(2L);
    assertThat(snapshot.executionTimingMillis()).isEqualTo(6D);
    assertThat(snapshot.guardChecks()).isEqualTo(2L);
    assertThat(snapshot.guardTimingMillis()).isEqualTo(0.006D);
  }

  @Test
  void timingBudgetUsesTheRollingWindowInsteadOfThePartialCurrentSecond() {
    long now = 120_000L;
    long previousSecond = now - 1_000L;
    for (int i = 0; i < 60; i++) {
      AbilityCheckTelemetry.recordUncachedCheck("adapt:agility/wall_jump", previousSecond, 1_000_000L, true);
    }

    assertThat(AbilityCheckTelemetry.checksPerSecond(now)).isZero();
    assertThat(AbilityCheckTelemetry.estimatedTimingMillisPerSecond(now)).isEqualTo(1D);
    assertThat(AbilityCheckTelemetry.timingBudgetPercent(now)).isEqualTo(2D);
  }

  @Test
  void subMicrosecondChecksKeepTheirPrecision() {
    long now = 240_000L;

    AbilityCheckTelemetry.recordUncachedCheck("adapt:agility/wall_jump", now, 1_900L, true);
    AbilityCheckTelemetry.recordUncachedCheck("adapt:agility/wall_jump", now, 200L, true);

    assertThat(AbilityCheckTelemetry.averageCheckMicros(now)).isCloseTo(1.05D, within(1.0E-9D));
    assertThat(AbilityCheckTelemetry.abilitySnapshots(now).get("adapt:agility/wall_jump").guardTimingMillis())
        .isCloseTo(0.0021D, within(1.0E-12D));
  }

  @Test
  void checksPerTickDividesByTheTicksTheServerActuallyRan() {
    long now = 300_000L;
    for (int second = 0; second < 60; second++) {
      long at = now - (second * 1_000L);
      for (int tick = 0; tick < 10; tick++) {
        AbilityCheckTelemetry.recordServerTick(at);
      }
    }
    for (int check = 0; check < 1_200; check++) {
      AbilityCheckTelemetry.recordUncachedCheck("adapt:agility/wall_jump", now, 1_000L, true);
    }

    assertThat(AbilityCheckTelemetry.checksPerTick(now)).isEqualTo(2D);
  }

  @Test
  void checksPerTickIsZeroWithoutObservedTicks() {
    long now = 360_000L;
    AbilityCheckTelemetry.recordUncachedCheck("adapt:agility/wall_jump", now, 1_000L, true);

    assertThat(AbilityCheckTelemetry.checksPerTick(now)).isZero();
  }

  @Test
  void keepsAbilityWindowsSeparateAndExpiresOldBuckets() {
    long now = System.currentTimeMillis();
    long expired = now - 60_000L;

    AbilityCheckTelemetry.recordUncachedCheck("adapt:agility/wall_jump", expired, 5_000_000L, true);
    AbilityCheckTelemetry.recordUncachedCheck("adapt:excavation/earth_mover", now, 2_000_000L, false);

    Map<String, AbilityCheckTelemetry.AbilitySnapshot> snapshots = AbilityCheckTelemetry.abilitySnapshots(now);
    assertThat(snapshots).doesNotContainKey("adapt:agility/wall_jump");
    assertThat(AbilityCheckTelemetry.abilityIds(now)).containsExactly("adapt:excavation/earth_mover");
    assertThat(snapshots.get("adapt:excavation/earth_mover").guardChecks()).isEqualTo(1L);
    assertThat(snapshots.get("adapt:excavation/earth_mover").guardTimingMillis()).isEqualTo(2D);
  }

  @Test
  void nestedExecutionScopesRecordOnlyTheOuterCallback() {
    long outer = AbilityCheckTelemetry.beginExecution("adapt:agility/wall_jump");
    long nested = AbilityCheckTelemetry.beginExecution("adapt:agility/wall_jump");

    AbilityCheckTelemetry.endExecution("adapt:agility/wall_jump", nested);
    AbilityCheckTelemetry.endExecution("adapt:agility/wall_jump", outer);

    Map<String, AbilityCheckTelemetry.AbilitySnapshot> snapshots =
        AbilityCheckTelemetry.abilitySnapshots(System.currentTimeMillis());
    assertThat(snapshots.get("adapt:agility/wall_jump").executionOps()).isEqualTo(1L);
  }

  @Test
  void boundHandlersShareNestedScopesAndRebindAfterResetAndPruning() {
    String id = "adapt:agility/wall_jump";
    AbilityCheckTelemetry.Execution first = new AbilityCheckTelemetry.Execution(id);
    AbilityCheckTelemetry.Execution second = new AbilityCheckTelemetry.Execution(id);
    for (int i = 0; i < 40; i++) {
      long outer = first.begin();
      second.end(second.begin());
      first.end(outer);
      second.end(second.begin());
    }
    long now = System.currentTimeMillis();
    assertThat(AbilityCheckTelemetry.abilitySnapshots(now).get(id).executionOps()).isEqualTo(80L);
    AbilityCheckTelemetry.clear();
    first.end(first.begin());
    second.end(second.begin());
    assertThat(AbilityCheckTelemetry.abilitySnapshots(System.currentTimeMillis()).get(id).executionOps()).isEqualTo(2L);
    assertThat(AbilityCheckTelemetry.abilitySnapshots(now + 65_000L)).isEmpty();
    second.end(second.begin());
    assertThat(AbilityCheckTelemetry.abilitySnapshots(System.currentTimeMillis()).get(id).executionOps()).isEqualTo(1L);
  }

  @Test
  void sampledExecutionTimingKeepsOperationCountsExact() {
    for (int i = 0; i < 32; i++) {
      long started = AbilityCheckTelemetry.beginExecution("adapt:agility/wall_jump");
      AbilityCheckTelemetry.endExecution("adapt:agility/wall_jump", started);
    }

    AbilityCheckTelemetry.AbilitySnapshot snapshot =
        AbilityCheckTelemetry.abilitySnapshots(System.currentTimeMillis()).get("adapt:agility/wall_jump");
    assertThat(snapshot.executionOps()).isEqualTo(32L);
    assertThat(snapshot.executionTimingMillis()).isGreaterThan(0D);
  }

  @Test
  void handlersTakingTurnsAreEachTimedAndNoSampleStandsForMoreThanSeventeenCalls() {
    for (int turns = 2; turns <= 16; turns++) {
      AbilityCheckTelemetry.clear();
      AbilityCheckTelemetry.Execution[] handlers = new AbilityCheckTelemetry.Execution[turns];
      int[] timed = new int[turns];
      for (int i = 0; i < turns; i++) {
        handlers[i] = new AbilityCheckTelemetry.Execution("adapt:agility/wall_jump");
      }
      int last = -1;
      for (int call = 0; call < 992; call++) {
        long started = handlers[call % turns].begin();
        if (started > Long.MIN_VALUE + 1L) {
          timed[call % turns]++;
          assertThat(call - last).isLessThanOrEqualTo(17);
          last = call;
        }
        handlers[call % turns].end(started);
      }
      assertThat(timed).doesNotContain(0);
    }
  }

  @Test
  void nestedDifferentAbilitiesKeepTheirOwnMeasuredExecution() {
    long outer = AbilityCheckTelemetry.beginExecution("adapt:agility/wall_jump");
    long nested = AbilityCheckTelemetry.beginExecution("adapt:excavation/earth_mover");

    AbilityCheckTelemetry.endExecution("adapt:excavation/earth_mover", nested);
    AbilityCheckTelemetry.endExecution("adapt:agility/wall_jump", outer);

    Map<String, AbilityCheckTelemetry.AbilitySnapshot> snapshots =
        AbilityCheckTelemetry.abilitySnapshots(System.currentTimeMillis());
    assertThat(snapshots.get("adapt:agility/wall_jump").executionOps()).isEqualTo(1L);
    assertThat(snapshots.get("adapt:excavation/earth_mover").executionOps()).isEqualTo(1L);
  }
}

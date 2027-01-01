package art.arcane.adapt.engine.fx;

import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.engine.tick.TickPressure;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.assertj.core.api.Assertions.assertThat;

class FxBudgetTest {
  @AfterEach
  void resetBudget() throws ReflectiveOperationException {
    setStatic("appliedBand", 0);
    setStatic("candidateBand", 0);
    setStatic("candidateSince", 0L);
    setStatic("lastSampleAt", 0L);
    TickPressure.reset();
  }

  @Test
  void publishesTheAveragePacketsPerTickOfTheLastCompletedSecond() {
    long second = 1_000_000L;
    for (int tick = 0; tick < 20; tick++) {
      FxBudget.foldTick(second + (tick * 50L), tick % 2 == 0 ? 300 : 100);
    }

    FxBudget.foldTick(second + 1_000L, 0);

    assertThat(FxBudget.averagePacketsPerTick(second + 1_050L)).isEqualTo(200D);
    assertThat(FxBudget.averagePacketsPerTick(second + 2_900L)).isEqualTo(200D);
  }

  @Test
  void aStoppedDirectorStopsPublishingItsLastAverage() {
    long second = 2_000_000L;
    FxBudget.foldTick(second, 400);
    FxBudget.foldTick(second + 1_000L, 0);

    assertThat(FxBudget.averagePacketsPerTick(second + 1_500L)).isEqualTo(400D);
    assertThat(FxBudget.averagePacketsPerTick(second + 10_000L)).isZero();
  }

  @Test
  void readingTheShedBandRefreshesItAfterTheServerRecovers() throws ReflectiveOperationException {
    setStatic("appliedBand", 4);
    setStatic("candidateBand", 0);
    setStatic("candidateSince", 0L);
    setStatic("lastSampleAt", 0L);

    assertThat(FxBudget.shedBand()).isZero();
  }

  @Test
  void globalPacketBudgetIsAHardCeilingForGameplayEffects() {
    FxBudget.resetTick();

    assertThat(FxBudget.tryConsume(FxPriority.GAMEPLAY, FxBudget.GLOBAL_PACKET_BUDGET))
        .isEqualTo(FxBudget.GLOBAL_PACKET_BUDGET);
    assertThat(FxBudget.tryConsume(FxPriority.GAMEPLAY, 1)).isZero();
  }

  @Test
  void refundedPacketsCanBeSpentAgainAndNeverGoBelowZero() {
    FxBudget.resetTick();
    long grant = FxBudget.grant(FxPriority.GAMEPLAY, FxBudget.GLOBAL_PACKET_BUDGET);

    FxBudget.refund(grant, 100);
    assertThat(FxBudget.tryConsume(FxPriority.GAMEPLAY, 200)).isEqualTo(100);

    FxBudget.refund(grant, FxBudget.GLOBAL_PACKET_BUDGET * 2);
    assertThat(FxBudget.usedPackets()).isZero();
  }

  @Test
  void aRefundAfterItsTickEndedLeavesTheNextTickAlone() {
    FxBudget.resetTick();
    long late = FxBudget.grant(FxPriority.AMBIENT, 100);
    FxBudget.resetTick();
    FxBudget.tryConsume(FxPriority.GAMEPLAY, 50);

    FxBudget.refund(late, 100);

    assertThat(FxBudget.usedPackets()).isEqualTo(50);
  }

  @Test
  void decorationLeavesPacketsForGameplay() {
    FxBudget.resetTick();
    FxBudget.tryConsume(FxPriority.AMBIENT, FxBudget.GLOBAL_PACKET_BUDGET);
    FxBudget.tryConsume(FxPriority.COMBAT, FxBudget.GLOBAL_PACKET_BUDGET);

    assertThat(FxBudget.tryConsume(FxPriority.COMBAT, 1)).isZero();
    assertThat(FxBudget.tryConsume(FxPriority.GAMEPLAY, 1)).isEqualTo(1);
  }

  @Test
  void crowdSoundsStopEarlierForFarAndLowPriorityOnesButNeverBeforeTheFirst() {
    assertThat(FxBudget.soundCeiling(FxPriority.COMBAT, 0D)).isGreaterThan(FxBudget.soundCeiling(FxPriority.COMBAT, 1D));
    assertThat(FxBudget.soundCeiling(FxPriority.COMBAT, 0D)).isGreaterThan(FxBudget.soundCeiling(FxPriority.AMBIENT, 0D));
    assertThat(FxBudget.soundCeiling(FxPriority.AMBIENT, 1D)).isPositive();
    assertThat(FxBudget.soundCeiling(FxPriority.GAMEPLAY, 0D)).isEqualTo(FxBudget.CROWD_SOUND_CAP);
  }

  @Test
  void ticksAtTheLimitHalveCrowdDecorationAndSpareGameplay() {
    int calm = FxBudget.emissionCeiling(FxPriority.COMBAT);
    for (int tick = 0; tick < 100; tick++) {
      TickPressure.record(50D);
    }

    assertThat(FxBudget.emissionCeiling(FxPriority.COMBAT)).isBetween((calm / 2) - 1, (calm / 2) + 1);
    assertThat(FxBudget.soundCeiling(FxPriority.AMBIENT, 1D)).isPositive();
    assertThat(FxBudget.emissionCeiling(FxPriority.GAMEPLAY)).isEqualTo(FxBudget.PER_VIEWER_EMISSION_CAP);
    assertThat(FxBudget.soundCeiling(FxPriority.GAMEPLAY, 0D)).isEqualTo(FxBudget.CROWD_SOUND_CAP);
  }

  private static void setStatic(String name, Object value) throws ReflectiveOperationException {
    Field field = FxBudget.class.getDeclaredField(name);
    field.setAccessible(true);
    field.set(null, value);
  }
}

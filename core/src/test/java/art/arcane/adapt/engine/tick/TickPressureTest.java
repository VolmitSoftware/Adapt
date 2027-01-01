package art.arcane.adapt.engine.tick;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class TickPressureTest {
  @BeforeEach
  @AfterEach
  void reset() {
    TickPressure.reset();
  }

  @Test
  void ticksWithRoomToSpareAddNoPressure() {
    record(20, 29D);
    assertThat(TickPressure.current()).isZero();
  }

  @Test
  void oneSlowTickRaisesItPartOfTheWayAndItPassesQuickly() {
    TickPressure.record(500D);
    assertThat(TickPressure.current()).isCloseTo(0.3D, within(1.0E-9D));
    record(7, 10D);
    assertThat(TickPressure.current()).isZero();
  }

  @Test
  void sustainedSlowTicksReachTheLimitAndCalmOnesRecoverWithinASecond() {
    record(15, 60D);
    assertThat(TickPressure.current()).isBetween(0.99D, 1D);
    record(20, 15D);
    assertThat(TickPressure.current()).isZero();
  }

  @Test
  void ticksBetweenCalmAndTheLimitSettleInBetween() {
    record(60, 40D);
    assertThat(TickPressure.current()).isCloseTo(0.5D, within(0.01D));
  }

  @Test
  void unusableTimesAreIgnored() {
    record(15, 60D);
    double before = TickPressure.current();
    TickPressure.record(Double.NaN);
    TickPressure.record(-1D);
    assertThat(TickPressure.current()).isEqualTo(before);
  }

  private static void record(int ticks, double millis) {
    for (int i = 0; i < ticks; i++) {
      TickPressure.record(millis);
    }
  }
}

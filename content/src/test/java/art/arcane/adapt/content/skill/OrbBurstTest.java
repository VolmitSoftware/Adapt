package art.arcane.adapt.content.skill;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OrbBurstTest {
  private static final long WINDOW = 60_000L;
  private static final int CAP = 250;

  @Test
  void pickupsUnderTheCapPayInFull() {
    OrbBurst burst = new OrbBurst();

    assertThat(burst.take(7, 0L, WINDOW, CAP)).isEqualTo(7);
    assertThat(burst.take(12, 1_000L, WINDOW, CAP)).isEqualTo(12);
  }

  @Test
  void aDumpIsClampedToWhatIsLeftOfTheWindow() {
    OrbBurst burst = new OrbBurst();
    burst.take(200, 0L, WINDOW, CAP);

    assertThat(burst.take(1_400, 5_000L, WINDOW, CAP)).isEqualTo(50);
    assertThat(burst.take(30, 6_000L, WINDOW, CAP)).isZero();
  }

  @Test
  void pickupsOlderThanTheWindowStopCounting() {
    OrbBurst burst = new OrbBurst();
    burst.take(200, 0L, WINDOW, CAP);
    burst.take(50, 30_000L, WINDOW, CAP);

    assertThat(burst.take(300, 60_000L, WINDOW, CAP)).isEqualTo(200);
    assertThat(burst.take(300, 90_000L, WINDOW, CAP)).isEqualTo(50);
  }

  @Test
  void aCapOfZeroOrLessTurnsTheLimitOff() {
    OrbBurst burst = new OrbBurst();

    assertThat(burst.take(5_000, 0L, WINDOW, 0)).isEqualTo(5_000);
    assertThat(burst.take(5_000, 0L, WINDOW, -1)).isEqualTo(5_000);
  }
}

package art.arcane.adapt.engine.world;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BurstThrottleTest {
  @Test
  void aMassXpGainDrawsOneLevelUpBurstForSeveralLevelUps() {
    BurstThrottle throttle = new BurstThrottle(AdaptPlayer.LEVEL_UP_BURST_INTERVAL_MS);

    assertThat(throttle.take(10_000L)).isTrue();
    assertThat(throttle.take(10_000L)).isFalse();
    assertThat(throttle.take(11_999L)).isFalse();
    assertThat(throttle.take(12_000L)).isTrue();
  }
}

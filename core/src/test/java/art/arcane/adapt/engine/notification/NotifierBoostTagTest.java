package art.arcane.adapt.engine.notification;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NotifierBoostTagTest {
  @Test
  void anActiveBoostFollowsTheXpGainsAsAPercent() {
    assertThat(Notifier.boostTag(1.24D)).endsWith("+24%");
    assertThat(Notifier.boostTag(2D)).endsWith("+100%");
  }

  @Test
  void noBoostOrAPenaltyAddsNothing() {
    assertThat(Notifier.boostTag(1D)).isEmpty();
    assertThat(Notifier.boostTag(1.004D)).isEmpty();
    assertThat(Notifier.boostTag(0.8D)).isEmpty();
    assertThat(Notifier.boostTag(Double.NaN)).isEmpty();
  }
}

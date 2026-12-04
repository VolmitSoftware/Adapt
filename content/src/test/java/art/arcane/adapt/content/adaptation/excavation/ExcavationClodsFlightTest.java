package art.arcane.adapt.content.adaptation.excavation;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ExcavationClodsFlightTest {
  @Test
  void claimCooldownCutCountsOneClodOnce() {
    ExcavationClods.Flight flight = new ExcavationClods.Flight(4D);

    assertThat(flight.claimCooldownCut()).isTrue();
    assertThat(flight.claimCooldownCut()).isFalse();
  }

  @Test
  void bounceUnpaidWithoutAFlyingClodLeavesHitsPaid() {
    ExcavationClods.Flight flight = new ExcavationClods.Flight(4D);

    assertThat(flight.bounceUnpaid(null, 2D)).isFalse();
    assertThat(flight.unpaid()).isFalse();
    assertThat(flight.damage()).isEqualTo(4D);
  }
}

package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class UnarmedHoldsTest {
  @Test
  void lightCreaturesFlyFullDistanceAndHeavyOnesShorterDownToAFloor() {
    assertThat(UnarmedHolds.throwScale(5.0D)).isEqualTo(1.0D);
    assertThat(UnarmedHolds.throwScale(UnarmedHolds.REFERENCE_MASS)).isEqualTo(1.0D);
    assertThat(UnarmedHolds.throwScale(80.0D)).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(UnarmedHolds.throwScale(10_000.0D)).isEqualTo(0.35D);
    assertThat(UnarmedHolds.throwScale(Double.NaN)).isEqualTo(1.0D);
  }

  @Test
  void heavyCreaturesAreHeldForLessTimeButAtLeastASecond() {
    assertThat(UnarmedHolds.holdTicks(10.0D, 100)).isEqualTo(100);
    assertThat(UnarmedHolds.holdTicks(80.0D, 100)).isEqualTo(50);
    assertThat(UnarmedHolds.holdTicks(80.0D, 30)).isEqualTo(20);
  }

  @Test
  void theThrowFollowsTheLookWithTheLiftAndShrinksWithMass() {
    Vec3 light = UnarmedHolds.throwVelocity(new Vec3(2.0D, 0.0D, 0.0D), 1.5D, 0.4D, 1.0D);
    assertThat(light).isEqualTo(new Vec3(1.5D, 0.4D, 0.0D));

    Vec3 heavy = UnarmedHolds.throwVelocity(new Vec3(0.0D, 0.0D, 1.0D), 1.5D, 0.4D, 80.0D);
    assertThat(heavy.z()).isCloseTo(0.75D, within(1.0E-9D));
    assertThat(heavy.y()).isCloseTo(0.2D, within(1.0E-9D));
  }
}

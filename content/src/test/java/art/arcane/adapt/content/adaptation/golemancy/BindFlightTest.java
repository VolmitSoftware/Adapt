package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class BindFlightTest {
  private static final BindFlight.Path PATH = new BindFlight.Path(new Vec3(3D, -1D, 0D), 2.7D, 1D, 40, 20);

  @Test
  void theCoreLeavesFromTheHand() {
    Transform start = PATH.at(0);

    assertThat(start.translation().length()).isLessThan(1.0E-9D);
    assertThat(start.scale().x()).isEqualTo(BindFlight.SIZE);
  }

  @Test
  void theCoreLandsOnTheShrinkingChestNotTheFeet() {
    Transform landed = PATH.at(20);
    double chest = (2.7D + ((1D - 2.7D) * 0.5D)) * 0.55D;

    assertThat(landed.translation().x()).isCloseTo(3D, within(1.0E-9D));
    assertThat(landed.translation().y()).isCloseTo(-1D + chest, within(1.0E-9D));
    assertThat(landed.scale().x()).isEqualTo(BindFlight.SIZE);
  }

  @Test
  void theCoreSinksIntoTheChestAfterLanding() {
    assertThat(PATH.length()).isEqualTo(20 + BindFlight.ABSORB_TICKS);
    assertThat(PATH.at(22).scale().x()).isBetween(0.01D, BindFlight.SIZE);
    assertThat(PATH.at(PATH.length()).scale().x()).isLessThan(0.01D);
  }

  @Test
  void aRecalledCoreEasesBackToTheHandAndShrinksAway() {
    Transform from = PATH.at(10);
    Transform midway = BindFlight.Path.back(from, BindFlight.RETURN_TICKS / 2);
    Transform home = BindFlight.Path.back(from, BindFlight.RETURN_TICKS);

    assertThat(midway.translation().length()).isCloseTo(from.translation().length() / 2D, within(1.0E-9D));
    assertThat(home.translation().length()).isLessThan(1.0E-9D);
    assertThat(home.scale().x()).isLessThan(0.01D);
    assertThat(BindFlight.Path.back(from, 0)).isEqualTo(from);
  }
}

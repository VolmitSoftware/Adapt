package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class AxeThrowReturnTest {
  @Test
  void theReturningAxeReachesEachCreatureInTurn() {
    Vec3 from = new Vec3(10D, 64D, 0D);
    Vec3 to = new Vec3(0D, 64D, 0D);
    Vec3 line = to.subtract(from);
    double lengthSquared = line.lengthSquared();
    assertThat(AxeThrow.returnStrikeDelay(new Vec3(9D, 64D, 0.5D), from, line, lengthSquared, 20)).isEqualTo(2);
    assertThat(AxeThrow.returnStrikeDelay(new Vec3(5D, 65D, 0D), from, line, lengthSquared, 20)).isEqualTo(10);
    assertThat(AxeThrow.returnStrikeDelay(new Vec3(-3D, 64D, 0D), from, line, lengthSquared, 20)).isEqualTo(20);
    assertThat(AxeThrow.returnStrikeDelay(new Vec3(1D, 1D, 1D), from, Vec3.ZERO, 0D, 20)).isZero();
  }

  @Test
  void fasterThrowsSpinFasterWithinBounds() {
    assertThat(AxeThrow.spinFor(0D)).isEqualTo(24D);
    assertThat(AxeThrow.spinFor(1D)).isEqualTo(48D);
    assertThat(AxeThrow.spinFor(10D)).isEqualTo(72D);
    assertThat(AxeThrow.spinFor(1D)).isGreaterThan(AxeThrow.spinFor(0.5D));
  }

  @Test
  void theCleaveYawIsTheLookYawAtTheArcCentre() {
    assertThat(AxeCleaveArc.yaw(new Vec3(0D, 0D, 1D))).isCloseTo(0D, within(1.0E-9D));
    assertThat(AxeCleaveArc.yaw(new Vec3(-1D, 0D, 0D))).isCloseTo(90D, within(1.0E-9D));
    assertThat(Math.abs(AxeCleaveArc.yaw(new Vec3(0D, 0D, -1D)))).isCloseTo(180D, within(1.0E-9D));
    assertThat(AxeCleaveArc.yaw(new Vec3(1D, 0D, 0D))).isCloseTo(-90D, within(1.0E-9D));
  }

  @Test
  void theCleaveHeadIsTheOffHandEndOfTheArc() {
    Vec3 head = AxeCleaveArc.head(new Vec3(0D, 0D, 1D), false, 90D);
    assertThat(head.x()).isCloseTo(1D, within(1.0E-9D));
    Vec3 left = AxeCleaveArc.head(new Vec3(0D, 0D, 1D), true, 90D);
    assertThat(left.x()).isCloseTo(-1D, within(1.0E-9D));
  }
}

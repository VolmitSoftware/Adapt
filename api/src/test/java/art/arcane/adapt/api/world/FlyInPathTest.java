package art.arcane.adapt.api.world;

import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.RigTimeline;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The shared item flight path: its ends, arc, shrink and turn, and the plain rig pose built on it. */
class FlyInPathTest {
  private static final Vec3 FEET = new Vec3(10.0D, 64.0D, 10.0D);

  @Test
  void theHandEndSitsAtHotbarHeightOnTheMainHandSideNeverAtTheEye() {
    Vec3 hand = FlyInPath.end(FlyInSpec.FlightEnd.HAND, FEET, 0.0D, 0.0D, 1.62D, 0.6D, false);
    assertClose(hand, new Vec3(10.0D - 0.35D, 64.9D, 10.3D));
    Vec3 left = FlyInPath.end(FlyInSpec.FlightEnd.HAND, FEET, 0.0D, 0.0D, 1.62D, 0.6D, true);
    assertClose(left, new Vec3(10.35D, 64.9D, 10.3D));
    assertThat(hand.y()).isLessThan(FEET.y() + 1.62D - 0.5D);
  }

  @Test
  void theOffHandEndMirrorsTheHand() {
    Vec3 off = FlyInPath.end(FlyInSpec.FlightEnd.OFF_HAND, FEET, 90.0D, 90.0D, 1.62D, 0.6D, false);
    // Facing -X at yaw 90, the right hand is -Z, so the off hand is +Z.
    assertClose(off, new Vec3(10.0D - 0.3D, 64.9D, 10.35D));
  }

  @Test
  void theMouthEndSitsBelowTheEyesInFrontOfTheHead() {
    Vec3 mouth = FlyInPath.end(FlyInSpec.FlightEnd.MOUTH, FEET, 0.0D, 180.0D, 1.3D, 0.9D, false);
    assertClose(mouth, new Vec3(10.0D, 64.0D + 1.105D, 10.0D - 0.675D));
  }

  @Test
  void thePointEndIsTheTargetItself() {
    assertClose(FlyInPath.end(FlyInSpec.FlightEnd.POINT, FEET, 30.0D, 30.0D, 1.62D, 0.6D, false), FEET);
  }

  @Test
  void onlySpotFlightsThatAreNotPointsLandWhole() {
    assertThat(FlyInPath.shrinks(FlyInSpec.FlightEnd.HAND, true)).isTrue();
    assertThat(FlyInPath.shrinks(FlyInSpec.FlightEnd.POINT, false)).isTrue();
    assertThat(FlyInPath.shrinks(FlyInSpec.FlightEnd.HAND, false)).isFalse();
  }

  @Test
  void thePathArcsByItsHeightAtTheMiddle() {
    Vec3 from = Vec3.ZERO;
    Vec3 to = new Vec3(4.0D, 0.0D, 0.0D);
    assertClose(FlyInPath.at(from, to, 1.0D, 0.0D), from);
    assertClose(FlyInPath.at(from, to, 1.0D, 0.5D), new Vec3(2.0D, 1.0D, 0.0D));
    assertClose(FlyInPath.at(from, to, 1.0D, 1.0D), to);
    assertClose(FlyInPath.tangent(from, to, 1.0D, 0.5D), new Vec3(1.0D, 0.0D, 0.0D));
    assertThat(FlyInPath.tangent(from, to, 1.0D, 0.0D).y()).isPositive();
    assertThat(FlyInPath.tangent(from, to, 1.0D, 1.0D).y()).isNegative();
  }

  @Test
  void anItemShrinksToNothingOverItsLastThreeTicksOnlyWhenItsEndTakesIt() {
    assertThat(FlyInPath.scale(5.0D, 8, true)).isEqualTo(FlyInPath.ITEM_SCALE);
    assertThat(FlyInPath.scale(6.5D, 8, true)).isCloseTo(FlyInPath.ITEM_SCALE * 0.5D, within(1.0E-9D));
    assertThat(FlyInPath.scale(8.0D, 8, true)).isZero();
    assertThat(FlyInPath.scale(8.0D, 8, false)).isEqualTo(FlyInPath.ITEM_SCALE);
  }

  @Test
  void aSpinTurnsAboutTheVerticalEighteenDegreesATick() {
    Vec3 east = new Vec3(1.0D, 0.0D, 0.0D);
    Quat first = FlyInPath.turn(FlyInSpec.Orientation.SPIN, east, 0.0D, FlyInPath.SPIN_PER_TICK);
    Quat later = FlyInPath.turn(FlyInSpec.Orientation.SPIN, east, 5.0D, FlyInPath.SPIN_PER_TICK);
    assertClose(DisplayRig.rotate(first, new Vec3(0.0D, 0.0D, 1.0D)), east);
    assertClose(DisplayRig.rotate(later, new Vec3(0.0D, 0.0D, 1.0D)), new Vec3(0.0D, 0.0D, -1.0D));
    assertClose(DisplayRig.rotate(later, Vec3.UP), Vec3.UP);
  }

  @Test
  void noseFirstPointsTheSpriteTipAlongThePath() {
    Vec3 tip = new Vec3(1.0D, 1.0D, 0.0D).normalize();
    for (Vec3 tangent : new Vec3[]{new Vec3(1.0D, 0.0D, 0.0D), new Vec3(0.0D, 0.6D, -0.8D), Vec3.UP}) {
      Quat turn = FlyInPath.turn(FlyInSpec.Orientation.NOSE_FIRST, tangent, 3.0D, FlyInPath.SPIN_PER_TICK);
      assertClose(DisplayRig.rotate(turn, tip), tangent);
    }
  }

  @Test
  void thePlainRigPoseFollowsThePathAndHidesItemsThatHaveNotLeft() {
    Vec3 from = new Vec3(0.0D, 64.0D, 0.0D);
    Vec3 to = new Vec3(4.0D, 64.0D, 0.0D);
    RigTimeline.Pose second = FlyInRig.pose(from, to, new FlyInSpec(2, 4, 1.0D, null), true, 2);
    assertThat(second.at(1).scale()).isEqualTo(Vec3.ZERO);
    assertThat(second.at(2).scale().x()).isEqualTo(FlyInPath.ITEM_SCALE);
    Transform middle = second.at(4);
    assertClose(middle.translation(), new Vec3(2.0D, 1.0D, 0.0D));
    assertThat(second.at(6).scale().x()).isZero();
    RigTimeline.Pose spot = FlyInRig.pose(from, to, new FlyInSpec(1, 4, 0.0D, null), false, 0);
    assertThat(spot.at(4).scale().x()).isEqualTo(FlyInPath.ITEM_SCALE);
    assertClose(spot.at(4).translation(), new Vec3(4.0D, 0.0D, 0.0D));
  }

  private static void assertClose(Vec3 actual, Vec3 expected) {
    assertThat(actual.x()).isCloseTo(expected.x(), within(1.0E-5D));
    assertThat(actual.y()).isCloseTo(expected.y(), within(1.0E-5D));
    assertThat(actual.z()).isCloseTo(expected.z(), within(1.0E-5D));
  }
}

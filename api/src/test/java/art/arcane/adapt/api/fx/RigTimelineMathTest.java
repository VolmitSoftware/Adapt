package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The easing stretch under load, the rotation blend and the share adapter of a rig timeline. */
class RigTimelineMathTest {
  @Test
  void easingStretchesWithTheTickLengthUpToTwiceTheStep() {
    assertThat(RigTimeline.stretch(2, 50D)).isEqualTo(2);
    assertThat(RigTimeline.stretch(2, 20D)).isEqualTo(2);
    assertThat(RigTimeline.stretch(2, 70D)).isEqualTo(3);
    assertThat(RigTimeline.stretch(2, 100D)).isEqualTo(4);
    assertThat(RigTimeline.stretch(2, 400D)).isEqualTo(4);
    assertThat(RigTimeline.stretch(1, 400D)).isEqualTo(2);
  }

  @Test
  void slerpRunsTheShortWayAndKeepsUnitLength() {
    Quat start = Quat.IDENTITY;
    Quat quarter = Quat.axisAngle(0F, 1F, 0F, (float) (Math.PI / 2D));
    Quat eighth = Quat.axisAngle(0F, 1F, 0F, (float) (Math.PI / 4D));
    assertClose(RigTimeline.slerp(start, quarter, 0D), start);
    assertClose(RigTimeline.slerp(start, quarter, 1D), quarter);
    assertClose(RigTimeline.slerp(start, quarter, 0.5D), eighth);
    Quat flipped = new Quat(-quarter.x(), -quarter.y(), -quarter.z(), -quarter.w());
    assertClose(RigTimeline.slerp(start, flipped, 0.5D), eighth);
  }

  @Test
  void aSharePoseIsHeldAtTheEnd() {
    RigTimeline.Pose pose = RigTimeline.Pose.share(10, (double share) -> Transform.IDENTITY.withTranslation(new Vec3(share, 0D, 0D)));
    assertThat(pose.at(0).translation().x()).isEqualTo(0D);
    assertThat(pose.at(5).translation().x()).isEqualTo(0.5D);
    assertThat(pose.at(14).translation().x()).isEqualTo(1D);
  }

  private static void assertClose(Quat actual, Quat expected) {
    assertThat(actual.x()).isCloseTo(expected.x(), within(1.0E-5F));
    assertThat(actual.y()).isCloseTo(expected.y(), within(1.0E-5F));
    assertThat(actual.z()).isCloseTo(expected.z(), within(1.0E-5F));
    assertThat(actual.w()).isCloseTo(expected.w(), within(1.0E-5F));
  }
}

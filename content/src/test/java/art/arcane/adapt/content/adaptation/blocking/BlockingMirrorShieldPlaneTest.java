package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;

class BlockingMirrorShieldPlaneTest {
  @Test
  void headOnShotComesStraightBack() {
    Vec3 bounced = BlockingMirror.offShield(new Vec3(0D, 0D, -2D), new Vec3(0D, 0D, 1D), 1D);
    assertThat(bounced.z()).isCloseTo(2D, within(1.0E-9D));
    assertThat(bounced.x()).isCloseTo(0D, within(1.0E-9D));
  }

  @Test
  void glancingShotKeepsItsSidewaysPart() {
    Vec3 bounced = BlockingMirror.offShield(new Vec3(1D, -0.5D, -2D), new Vec3(0D, 0.8D, 1D), 0.5D);
    assertThat(bounced.x()).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(bounced.y()).isCloseTo(-0.25D, within(1.0E-9D));
    assertThat(bounced.z()).isCloseTo(1D, within(1.0E-9D));
  }

  @Test
  void shotFromBehindTheFaceIsTurnedAround() {
    Vec3 bounced = BlockingMirror.offShield(new Vec3(0D, 0D, 1D), new Vec3(0D, 0D, 1D), 1D);
    assertThat(bounced.z()).isCloseTo(-1D, within(1.0E-9D));
  }

  @Test
  void aShotBlockedFromBehindLeavesBehindTheDefender() {
    Loc eye = new Loc(mock(WorldRef.class), 0D, 65D, 0D, 0F, 0F);
    Loc exit = BlockingMirror.exit(eye, new Vec3(0D, 0D, -3D));
    assertThat(eye.direction().z()).isPositive();
    assertThat(exit.z()).isCloseTo(-0.55D, within(1.0E-9D));
    assertThat(exit.y()).isCloseTo(65D, within(1.0E-9D));
  }
}

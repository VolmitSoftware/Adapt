package art.arcane.adapt.content.fx;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class FieldVolumeRigTest {
  @Test
  void theShellIsABallForASphereOrDomeAndAsTallAsTheFieldForACylinderOrBox() {
    assertThat(FieldVolumeRig.shellSize(FieldSpec.Shape.SPHERE, 3D, 1D)).isEqualTo(new Vec3(3D, 3D, 3D));
    assertThat(FieldVolumeRig.shellSize(FieldSpec.Shape.DOME, 2.5D, 1D)).isEqualTo(new Vec3(2.5D, 2.5D, 2.5D));
    assertThat(FieldVolumeRig.shellSize(FieldSpec.Shape.CYLINDER, 3D, 1.5D)).isEqualTo(new Vec3(3D, 1.5D, 3D));
    assertThat(FieldVolumeRig.shellSize(FieldSpec.Shape.BOX, 2D, 0.8D)).isEqualTo(new Vec3(2D, 0.8D, 2D));
  }

  @Test
  void theFloorRingLiesJustAboveTheFootOrAtTheBottomOfASphere() {
    assertThat(FieldVolumeRig.floorCentre(FieldSpec.Shape.DOME, 3D).y()).isCloseTo(0.06D, within(1.0E-9D));
    assertThat(FieldVolumeRig.floorCentre(FieldSpec.Shape.SPHERE, 3D).y()).isCloseTo(-2.94D, within(1.0E-9D));
  }

  @Test
  void theFillSpreadsOverTheWholeFloorAndNotRoundItsEdge() {
    List<Vec3> points = FieldVolumeRig.fillPoints(4D, 1.5D, 200, new Random(9));

    assertThat(points).hasSize(200);
    int middle = 0;
    for (Vec3 point : points) {
      double across = Math.hypot(point.x(), point.z());
      assertThat(across).isLessThanOrEqualTo(4D);
      assertThat(point.y()).isBetween(0.1D, 1.5D);
      if (across < 2D) {
        middle++;
      }
    }
    assertThat(middle).isBetween(30, 70);
  }

  @Test
  void theFillDrawsOneParticlePerPointThroughTheHandedEmitterOnly() {
    FxEmitter emitter = mock(FxEmitter.class);
    ParticleSpec smoke = Particles.LARGE_SMOKE;

    FieldVolumeRig.fill(emitter, smoke, 3D, 1D, 6);

    ArgumentCaptor<Double> x = ArgumentCaptor.forClass(Double.class);
    ArgumentCaptor<Double> z = ArgumentCaptor.forClass(Double.class);
    verify(emitter, times(6)).particle(eq(smoke), eq(1), x.capture(), anyDouble(), z.capture(), eq(0D), eq(0D));
    for (int index = 0; index < 6; index++) {
      assertThat(Math.hypot(x.getAllValues().get(index), z.getAllValues().get(index))).isLessThanOrEqualTo(3D);
    }
    verify(emitter, times(0)).ring(any(), anyDouble(), anyInt(), anyDouble());
  }

  @Test
  void aPackShellNeedsALifetime() {
    assertThat(FieldVolumeRig.pack(mock(ContentComponent.class), null, FxKind.AESTHETIC, null, PackLook.VEIL, null, null,
        FieldSpec.Shape.DOME, 3D, 3D, 0)).isNull();
  }
}

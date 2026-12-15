package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BloodThreadTest {
  @Test
  void onlyTheMovingSpanBetweenSourceAndRecipientIsVisible() {
    for (Vec3 span : List.of(new Vec3(7, -.45, 1), new Vec3(-2, 0, -2), Vec3.UP, Vec3.ZERO)) {
      for (int index = 0; index < 8; index++) {
        var thread = new BloodThread(span, index, 4);
        assertThat(thread.point(0, 2).length()).isZero();
        assertThat(thread.point(1, 6).distance(span)).isLessThan(1e-8);
        assertThat(thread.width(5)).isBetween(.04, .09);
        assertThat(thread.point(0, 11).distance(span)).isLessThan(1e-8);
        assertThat(thread.width(11)).isZero();
        for (int tick = 1; tick < BloodThread.TICKS; tick++) {
          for (int i = 0; i < BloodThread.SEGMENTS; i++) {
            var pose = thread.segment(i, tick);
            var tip = DisplayRig.rotate(pose.leftRotation(), Vec3.UP.multiply(pose.scale().y() * .5));
            assertThat(pose.translation().add(tip).distance(thread.point((i + 1D) / BloodThread.SEGMENTS, tick)))
                .isLessThan(.02);
          }
        }
      }
    }
  }
}

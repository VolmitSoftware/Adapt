package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.adaptation.rift.KernelWorld;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ChronosRewindTraceTest {
  private static ChronosRewindTrail.Sample sample(long at, String world, double x, double health) {
    return new ChronosRewindTrail.Sample(at, world, x, 64D, 0D, 0F, 0F, health);
  }

  @Test
  void trailKeepsOneSampleAtTheWindowStartAndDropsOlder() {
    ChronosRewindTrail trail = new ChronosRewindTrail();
    for (long at = 0; at <= 15000; at += 100) {
      trail.record(sample(at, "overworld", at / 1000D, at), 10000);
    }

    assertThat(trail.oldest().at()).isEqualTo(5000);
    assertThat(trail.oldest().health()).isEqualTo(5000D);
    assertThat(trail.size()).isEqualTo(101);
  }

  @Test
  void trailStartsOverInAnotherWorld() {
    ChronosRewindTrail trail = new ChronosRewindTrail();
    trail.record(sample(0, "overworld", 0D, 20D), 10000);
    trail.record(sample(100, "overworld", 1D, 20D), 10000);
    trail.record(sample(200, "the_nether", 5D, 8D), 10000);

    assertThat(trail.size()).isEqualTo(1);
    assertThat(trail.oldest().world()).isEqualTo("the_nether");
  }

  @Test
  void reversePathRunsFromNowBackToTheOldestSampleEvenlyInTime() {
    ChronosRewindTrail trail = new ChronosRewindTrail();
    for (long at = 0; at <= 10000; at += 100) {
      trail.record(sample(at, "overworld", at / 100D, 20D), 10000);
    }

    List<Vec3> path = trail.reversePath(new Vec3(100D, 64D, 0D), 10000, 11);

    assertThat(path).hasSize(11);
    assertThat(path.get(0)).isEqualTo(new Vec3(100D, 64D, 0D));
    assertThat(path.get(5).x()).isCloseTo(50D, within(1.0E-9D));
    assertThat(path.get(10)).isEqualTo(new Vec3(0D, 64D, 0D));
    for (int index = 1; index < path.size(); index++) {
      assertThat(path.get(index).x()).isLessThan(path.get(index - 1).x());
    }
  }

  @Test
  void reversePathIsEmptyWithoutSamples() {
    assertThat(new ChronosRewindTrail().reversePath(Vec3.ZERO, 0, 20)).isEmpty();
  }

  @Test
  void kernelWalksTheGrantedWayBackAndStopsOnItsEnd() {
    List<Vec3> way = new ArrayList<>();
    for (int index = 0; index <= 40; index++) {
      way.add(new Vec3(40D - index, 64D, index % 2));
    }
    MotionTuning tuning = ChronosTraceKernel.tuning(2, way, 24);
    assertThat(tuning.scalars()).hasSizeLessThanOrEqualTo(64);

    ChronosTraceKernel kernel = new ChronosTraceKernel();
    MotionState state = MotionState.IDLE.enter(ChronosTraceKernel.TRACING, Vec3.ZERO);
    Vec3 body = way.get(0);
    double lastX = body.x();
    for (int tick = 1; tick <= 24; tick++) {
      KernelWorld world = new KernelWorld().at(body);
      MotionResult step = kernel.step(world, world, state, tuning);
      assertThat(step.acted()).isTrue();
      assertThat(step.gravityScale()).isZero();
      assertThat(step.velocity()).isEqualTo(Vec3.ZERO);
      body = body.add(step.displacement());
      assertThat(body.x()).isLessThan(lastX);
      lastX = body.x();
      state = step.state();
    }

    assertThat(body.x()).isCloseTo(0D, within(1.0E-9D));
    assertThat(state.phase()).isZero();
    KernelWorld world = new KernelWorld().at(body);
    assertThat(kernel.step(world, world, state, tuning).acted()).isFalse();
  }

  @Test
  void kernelPassesWithoutAWay() {
    ChronosTraceKernel kernel = new ChronosTraceKernel();
    KernelWorld world = new KernelWorld().at(Vec3.ZERO);
    MotionState state = MotionState.IDLE.enter(ChronosTraceKernel.TRACING, Vec3.ZERO);

    assertThat(kernel.step(world, world, state, MotionTuning.ofLevel(1)).acted()).isFalse();
    assertThat(kernel.step(world, world, MotionState.IDLE, MotionTuning.ofLevel(1)).acted()).isFalse();
  }
}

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
  void rescueNeedsANonlethalCrossingAndRespectsThePlayersThreshold() {
    assertThat(ChronosRewind.Rescue.CRITICAL.crossed(12, 20, 7)).isTrue();
    assertThat(ChronosRewind.Rescue.CRITICAL.crossed(5, 20, 2)).isFalse();
    assertThat(ChronosRewind.Rescue.CRITICAL.crossed(20, 20, 20)).isFalse();
    assertThat(ChronosRewind.Rescue.HALF.crossed(21, 40, 1)).isTrue();
    assertThat(ChronosRewind.Rescue.MANUAL.crossed(20, 20, 19)).isFalse();
  }

  @Test
  void shadowsSkipPausesAndTheLandingAndFollowTheRecordedTurn() {
    var start = sample(1, "world", 0, 20);
    var turn = sample(2, "world", 2, 20);
    var end = new ChronosRewindTrail.Sample(3, "world", 2, 65, 1, 95, -12, 20);
    assertThat(RewindShadows.select(List.of())).isEmpty();
    assertThat(RewindShadows.select(List.of(start, start))).isEmpty();
    assertThat(RewindShadows.select(List.of(start, turn, end, end))).containsExactly(end, turn);
  }

  @Test
  void aLongTraceSpreadsSixShadowsAcrossTheWholeRun() {
    List<ChronosRewindTrail.Sample> path = new ArrayList<>();
    for (int i = 0; i <= 24; i++) {
      path.add(sample(i, "world", i, 20));
    }
    assertThat(RewindShadows.select(path)).extracting(ChronosRewindTrail.Sample::x)
        .containsExactly(24D, 20D, 16D, 12D, 8D, 4D);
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

  private static List<Vec3> line(double... xs) {
    List<Vec3> way = new ArrayList<>();
    for (double x : xs) {
      way.add(new Vec3(x, 64D, 0D));
    }
    return way;
  }

  @Test
  void runIsPacedByDistanceNotByWaypoint() {
    List<Vec3> bunched = line(0D, 0.1D, 0.2D, 0.3D, 10D);
    List<Vec3> even = line(0D, 2.5D, 5D, 7.5D, 10D);

    for (int step = 0; step <= 20; step++) {
      double share = step / 20D;
      assertThat(ChronosTraceKernel.along(bunched, share).x())
          .isCloseTo(ChronosTraceKernel.along(even, share).x(), within(1.0E-9D));
    }
    assertThat(ChronosTraceKernel.along(bunched, 0.5D).x()).isCloseTo(5D, within(1.0E-9D));
  }

  @Test
  void runEasesInAndOutAndNeverTurnsBack() {
    List<Vec3> way = line(0D, 1D, 4D, 4D, 9D, 10D);
    double first = ChronosTraceKernel.along(way, 0.05D).x();
    double middle = ChronosTraceKernel.along(way, 0.525D).x() - ChronosTraceKernel.along(way, 0.475D).x();
    double last = 10D - ChronosTraceKernel.along(way, 0.95D).x();

    assertThat(first).isLessThan(middle);
    assertThat(last).isCloseTo(first, within(1.0E-9D));
    double before = -1D;
    for (int step = 0; step <= 40; step++) {
      double x = ChronosTraceKernel.along(way, step / 40D).x();
      assertThat(x).isGreaterThan(before);
      before = x;
    }
  }

  @Test
  void runStartsAndEndsOnItsWaypoints() {
    List<Vec3> way = line(3D, 3D, 5D, 8D, 8D);

    assertThat(ChronosTraceKernel.along(way, 0D)).isEqualTo(way.get(0));
    assertThat(ChronosTraceKernel.along(way, 1D)).isEqualTo(way.get(4));
    assertThat(ChronosTraceKernel.along(way, -1D)).isEqualTo(way.get(0));
    assertThat(ChronosTraceKernel.along(way, 2D)).isEqualTo(way.get(4));
  }

  @Test
  void runStepsNeverExceedTheEasedPeakOnAnUnevenWay() {
    List<Vec3> way = line(0D, 0D, 0D, 6D, 6.2D, 6.4D, 12D);
    int ticks = 20;
    double peak = 12D * 1.5D / ticks;
    Vec3 at = way.get(0);
    for (int tick = 1; tick <= ticks; tick++) {
      Vec3 next = ChronosTraceKernel.along(way, (double) tick / ticks);
      assertThat(next.distance(at)).isLessThanOrEqualTo(peak + 1.0E-9D);
      at = next;
    }
  }

  @Test
  void aWayWithNoLengthIsPacedByWaypoint() {
    List<Vec3> still = line(2D, 2D, 2D);

    assertThat(ChronosTraceKernel.pace(still, 0.5D)).containsExactly(1D, 0D);
    assertThat(ChronosTraceKernel.along(still, 0.5D)).isEqualTo(new Vec3(2D, 64D, 0D));
    assertThat(ChronosTraceKernel.pace(line(1D), 0.7D)).containsExactly(0D, 0D);
  }
}

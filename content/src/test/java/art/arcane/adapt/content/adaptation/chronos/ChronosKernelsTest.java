package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.adaptation.rift.KernelWorld;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ChronosKernelsTest {
  private static final Id REWIND = Id.adapt("chronos/rewind");
  private static final Id WATCH = Id.adapt("chronos/pocket_watch");

  @Test
  void snapCoversTheWholeWayToTheArmedPointThenStops() {
    ChronosSnapKernel kernel = new ChronosSnapKernel(REWIND, ChronosCues.REWIND, false);
    KernelWorld world = new KernelWorld().at(new Vec3(10D, 64D, 10D)).press(REWIND);
    MotionTuning armed = ChronosSnapKernel.armed(2, new Vec3(4D, 70D, 12D), 32D);

    MotionResult snap = kernel.step(world, world, MotionState.IDLE, armed);
    MotionResult stop = kernel.step(world.release(), world, snap.state(), armed);

    assertThat(snap.acted()).isTrue();
    assertThat(snap.displacement()).isEqualTo(new Vec3(-6D, 6D, 2D));
    assertThat(snap.cue().id()).isEqualTo(ChronosCues.REWIND);
    assertThat(stop.acted()).isTrue();
    assertThat(stop.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void serverStartedSnapCoversTheWayToTheEnteredTarget() {
    ChronosSnapKernel kernel = new ChronosSnapKernel(ChronosSnapKernel.SERVER_SNAP, ChronosCues.REWIND, false);
    KernelWorld world = new KernelWorld().at(new Vec3(10D, 64D, 10D));
    MotionState entered = MotionState.IDLE.enter(ChronosSnapKernel.SNAPPING, new Vec3(2D, 64D, 10D));

    MotionResult snap = kernel.step(world, world, entered, new MotionTuning(1, Map.of()));

    assertThat(snap.acted()).isTrue();
    assertThat(snap.displacement()).isEqualTo(new Vec3(-8D, 0D, 0D));
    assertThat(snap.noCollideTicks()).isPositive();
  }

  @Test
  void sneakingSnapWaitsForSneak() {
    ChronosSnapKernel kernel = new ChronosSnapKernel(REWIND, ChronosCues.REWIND, true);
    KernelWorld world = new KernelWorld().at(new Vec3(0D, 64D, 0D)).press(REWIND);

    assertThat(kernel.step(world, world, MotionState.IDLE,
        ChronosSnapKernel.armed(1, new Vec3(4D, 64D, 0D), 32D)).acted()).isFalse();
  }

  @Test
  void snapDoesNothingUnarmedOrOutOfReach() {
    ChronosSnapKernel kernel = new ChronosSnapKernel(REWIND, ChronosCues.REWIND, false);
    KernelWorld world = new KernelWorld().at(new Vec3(0D, 64D, 0D)).press(REWIND);

    assertThat(kernel.step(world, world, MotionState.IDLE, MotionTuning.ofLevel(1)).acted()).isFalse();
    assertThat(kernel.step(world, world, MotionState.IDLE,
        ChronosSnapKernel.armed(1, new Vec3(100D, 64D, 0D), 32D)).acted()).isFalse();
  }

  @Test
  void driftScalesGravityAndClampsDescentWhileHeld() {
    ChronosDriftKernel kernel = new ChronosDriftKernel(WATCH);
    KernelWorld world = new KernelWorld().airborne().moving(new Vec3(0.2D, -0.6D, 0D)).hold(WATCH);
    MotionTuning tuning = new MotionTuning(1, Map.of(ChronosDriftKernel.GRAVITY, 0.25D,
        ChronosDriftKernel.MAX_FALL, 0.1D, ChronosDriftKernel.BUDGET, 3D));

    MotionResult first = kernel.step(world, world, MotionState.IDLE, tuning);

    assertThat(first.acted()).isTrue();
    assertThat(first.gravityScale()).isCloseTo(0.25D, within(1.0E-9D));
    assertThat(first.velocity()).isEqualTo(new Vec3(0.2D, -0.1D, 0D));
    assertThat(first.cue()).isNotNull();

    MotionState state = first.state();
    for (int tick = 0; tick < 3; tick++) {
      state = kernel.step(world, world, state, tuning).state();
    }
    assertThat(kernel.step(world, world, state, tuning).acted()).isFalse();
  }

  @Test
  void driftHoversFirstAndResetsOnLanding() {
    ChronosDriftKernel kernel = new ChronosDriftKernel(WATCH);
    KernelWorld world = new KernelWorld().airborne().moving(new Vec3(0D, -0.4D, 0D)).hold(WATCH);
    MotionTuning tuning = new MotionTuning(1, Map.of(ChronosDriftKernel.HOVER, 2D, ChronosDriftKernel.BUDGET, 10D));

    MotionResult hover = kernel.step(world, world, MotionState.IDLE, tuning);
    assertThat(hover.gravityScale()).isZero();
    assertThat(hover.velocity().y()).isZero();

    KernelWorld landed = new KernelWorld().hold(WATCH);
    MotionResult reset = kernel.step(landed, landed, hover.state(), tuning);
    assertThat(reset.acted()).isFalse();
    assertThat(reset.state().phase()).isZero();
  }

  @Test
  void driftNeedsAFallAndTheHeldKey() {
    ChronosDriftKernel kernel = new ChronosDriftKernel(WATCH);
    KernelWorld rising = new KernelWorld().airborne().moving(new Vec3(0D, 0.3D, 0D)).hold(WATCH);
    KernelWorld released = new KernelWorld().airborne().moving(new Vec3(0D, -0.3D, 0D));

    assertThat(kernel.step(rising, rising, MotionState.IDLE, MotionTuning.ofLevel(1)).acted()).isFalse();
    assertThat(kernel.step(released, released, MotionState.IDLE, MotionTuning.ofLevel(1)).acted()).isFalse();
  }

  @Test
  void accelerationDoublesToTheCapAndCostsTheExtraTime() {
    assertThat(ChronosAcceleration.nextFactor(1D, 8D)).isEqualTo(2D);
    assertThat(ChronosAcceleration.nextFactor(2D, 8D)).isEqualTo(4D);
    assertThat(ChronosAcceleration.nextFactor(4D, 6D)).isEqualTo(6D);
    assertThat(ChronosAcceleration.cap(4D, 2D, 3, 16D)).isEqualTo(8D);
    assertThat(ChronosAcceleration.cap(4D, 8D, 5, 16D)).isEqualTo(16D);
    assertThat(ChronosAcceleration.cost(4D, 200, 0.5D)).isCloseTo(15D, within(1.0E-9D));
    assertThat(ChronosAcceleration.affordableTicks(4D, 15D, 0.5D, 600)).isEqualTo(200);
    assertThat(ChronosAcceleration.affordableTicks(4D, 100D, 0.5D, 600)).isEqualTo(600);
    assertThat(ChronosAcceleration.affordableTicks(4D, 0D, 0.5D, 600)).isZero();
  }
}

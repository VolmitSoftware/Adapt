package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class RiftBlinkKernelTest {
  private static final Id TRIGGER = Id.adapt("rift/blink");
  private static final RiftBlinkKernel KERNEL = new RiftBlinkKernel(TRIGGER);

  private static MotionTuning tuning(double distance) {
    return new MotionTuning(1, Map.of(RiftBlinkKernel.DISTANCE, distance, RiftBlinkKernel.COOLDOWN, 40D,
        RiftBlinkKernel.CARRY, 0.5D));
  }

  @Test
  void blinkLandsOnTheFloorAtFullReachWhenTheLineIsClear() {
    KernelWorld world = new KernelWorld().floor(-2, 30, -1).at(new Vec3(0.5D, 0D, 0.5D)).press(TRIGGER);

    MotionResult result = KERNEL.step(world, world, MotionState.IDLE, tuning(10D));

    assertThat(result.acted()).isTrue();
    assertThat(result.displacement().x()).isCloseTo(10D, within(1.0E-9D));
    assertThat(result.displacement().y()).isCloseTo(0D, within(1.0E-9D));
    assertThat(result.state().cooldownTicks()).isEqualTo(40);
    assertThat(result.cue()).isNotNull();
    assertThat(result.cue().id()).isEqualTo(RiftCues.BLINK);
    assertThat(result.cue().args().flag("predicted")).isTrue();
    assertThat(result.cue().args().number("dx", 0)).isEqualTo(result.displacement().x());
    assertThat(result.cue().args().number("dy", -1)).isEqualTo(result.displacement().y());
    assertThat(result.cue().args().number("dz", -1)).isEqualTo(result.displacement().z());
  }

  @Test
  void blinkStopsShortOfAWall() {
    KernelWorld world = new KernelWorld().floor(-2, 30, -1).at(new Vec3(0.5D, 0D, 0.5D)).press(TRIGGER);
    world.solid(6, 0, 0).solid(6, 1, 0);

    MotionResult result = KERNEL.step(world, world, MotionState.IDLE, tuning(12D));

    assertThat(result.acted()).isTrue();
    assertThat(world.collides(result.displacement().x(), result.displacement().y(), result.displacement().z())).isFalse();
    assertThat(result.displacement().x()).isLessThan(5.3D).isGreaterThanOrEqualTo(4.5D);
  }

  @Test
  void blinkFromMidJumpLandsOnTheFloorBelow() {
    KernelWorld world = new KernelWorld().floor(-2, 30, -1).at(new Vec3(0.5D, 0.42D, 0.5D)).airborne()
        .press(TRIGGER);

    MotionResult result = KERNEL.step(world, world, MotionState.IDLE, tuning(10D));

    assertThat(result.acted()).isTrue();
    assertThat(result.displacement().x()).isCloseTo(10D, within(1.0E-9D));
    assertThat(result.displacement().y()).isBetween(-0.42D, -0.42D + 0.0625D);
    Vec3 landing = result.displacement();
    assertThat(world.collides(landing.x(), landing.y(), landing.z())).isFalse();
  }

  @Test
  void blinkSettlesDownOntoALowerFloorWithinTheSnapDepth() {
    KernelWorld world = new KernelWorld().floor(-2, 3, -1).floor(4, 30, -4).at(new Vec3(0.5D, 0D, 0.5D))
        .press(TRIGGER);

    MotionResult result = KERNEL.step(world, world, MotionState.IDLE, tuning(8D));

    assertThat(result.acted()).isTrue();
    assertThat(result.displacement().y()).isCloseTo(-3D, within(1.0E-9D));
  }

  @Test
  void blinkCarriesMomentumOnTheTickAfter() {
    KernelWorld world = new KernelWorld().floor(-2, 30, -1).at(new Vec3(0.5D, 0D, 0.5D)).press(TRIGGER);
    MotionResult blink = KERNEL.step(world, world, MotionState.IDLE, tuning(6D));

    MotionResult after = KERNEL.step(world.release(), world, blink.state(), tuning(6D));

    assertThat(after.acted()).isTrue();
    assertThat(after.velocity().x()).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(after.state().phase()).isZero();
  }

  @Test
  void blinkWaitsOutItsCooldownAndNeedsTheTrigger() {
    KernelWorld world = new KernelWorld().floor(-2, 30, -1).at(new Vec3(0.5D, 0D, 0.5D));
    assertThat(KERNEL.step(world, world, MotionState.IDLE, tuning(6D)).acted()).isFalse();

    world.press(TRIGGER);
    MotionResult cooling = KERNEL.step(world, world, MotionState.IDLE.withCooldown(5), tuning(6D));
    assertThat(cooling.acted()).isFalse();
    assertThat(cooling.state().cooldownTicks()).isEqualTo(4);
  }

  @Test
  void blinkFindsNothingWhenWalledIn() {
    KernelWorld world = new KernelWorld().floor(-2, 30, -1).at(new Vec3(0.5D, 0D, 0.5D)).press(TRIGGER);
    world.solid(1, 0, 0).solid(1, 1, 0);

    assertThat(KERNEL.step(world, world, MotionState.IDLE, tuning(12D)).acted()).isFalse();
  }

  @Test
  void phasingBlinkPassesThroughAWallAndStartsWithNoCollision() {
    KernelWorld world = new KernelWorld().floor(-2, 30, -1).at(new Vec3(0.5D, 0D, 0.5D)).press(TRIGGER);
    world.solid(1, 0, 0).solid(1, 1, 0);
    MotionTuning phasing = new MotionTuning(1, Map.of(RiftBlinkKernel.DISTANCE, 8D, RiftBlinkKernel.PHASE, 1D));

    MotionResult result = KERNEL.step(world, world, MotionState.IDLE, phasing);

    assertThat(result.acted()).isTrue();
    assertThat(result.displacement().x()).isCloseTo(8D, within(1.0E-9D));
    assertThat(result.noCollideTicks()).isPositive();
    assertThat(result.departure()).isNotNull();
  }

  @Test
  void reachGrowsUnderwaterAndAtARun() {
    MotionTuning stretched = new MotionTuning(1, Map.of(RiftBlinkKernel.DISTANCE, 10D,
        RiftBlinkKernel.WATER_REACH, 1.5D, RiftBlinkKernel.SPEED_REACH, 4D));
    KernelWorld still = new KernelWorld();
    KernelWorld swimming = new KernelWorld().in(MotionBody.Fluid.WATER);
    KernelWorld running = new KernelWorld().moving(new Vec3(0.4D, 0D, 0D));

    assertThat(RiftBlinkKernel.reach(still, stretched)).isEqualTo(10D);
    assertThat(RiftBlinkKernel.reach(swimming, stretched)).isEqualTo(15D);
    assertThat(RiftBlinkKernel.reach(running, stretched)).isEqualTo(14D);
  }

  @Test
  void lavaGroundLetsTheBlinkStopOnALavaSurface() {
    KernelWorld world = new KernelWorld().floor(-2, 3, -1).at(new Vec3(0.5D, 0D, 0.5D)).press(TRIGGER);
    for (int x = 4; x <= 30; x++) {
      world.lava(x, -2, 0);
    }
    Map<String, Double> scalars = Map.of(RiftBlinkKernel.DISTANCE, 8D, RiftBlinkKernel.COOLDOWN, 40D,
        RiftBlinkKernel.SNAP, 3D, RiftBlinkKernel.LAVA_GROUND, 1D);

    MotionResult result = KERNEL.step(world, world, MotionState.IDLE, new MotionTuning(1, scalars));

    assertThat(result.acted()).isTrue();
    assertThat(result.displacement().x()).isCloseTo(8D, within(1.0E-9D));
    assertThat(result.displacement().y()).isCloseTo(-1D, within(1.0E-9D));
  }

  @Test
  void withoutLavaGroundTheBlinkWillNotStopOverLava() {
    KernelWorld world = new KernelWorld().floor(-2, 3, -1).at(new Vec3(0.5D, 0D, 0.5D)).press(TRIGGER);
    for (int x = 4; x <= 30; x++) {
      world.lava(x, -2, 0);
    }
    Map<String, Double> scalars = Map.of(RiftBlinkKernel.DISTANCE, 8D, RiftBlinkKernel.COOLDOWN, 40D,
        RiftBlinkKernel.SNAP, 3D);

    MotionResult result = KERNEL.step(world, world, MotionState.IDLE, new MotionTuning(1, scalars));

    assertThat(result.acted()).isTrue();
    assertThat(result.displacement().x()).isLessThan(4D);
  }
}

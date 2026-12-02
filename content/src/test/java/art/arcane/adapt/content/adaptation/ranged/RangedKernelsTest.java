package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.motion.WallContact;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class RangedKernelsTest {
  private static final VanillaAction BIND = VanillaAction.USE;
  private static final Id CUE = Id.adapt("ranged/test_cue");
  private static final MotionTuning LEVEL = MotionTuning.ofLevel(1);

  private static MotionState draw(MotionAbility kernel, KernelRig.Body body, KernelRig.Input input, int ticks) {
    MotionState state = MotionState.IDLE;
    input.hold(BIND);
    for (int tick = 0; tick < ticks; tick++) {
      state = kernel.step(body, input, state, LEVEL).state();
    }
    return state;
  }

  @Test
  void recoilKicksAgainstTheAimOnAnAirborneRelease() {
    MotionAbility kernel = RangedKernels.recoil(0.9D, 0.1D, false, 10, CUE);
    KernelRig.Body body = new KernelRig.Body();
    KernelRig.Input input = new KernelRig.Input();
    MotionState state = draw(kernel, body, input, 6);

    MotionResult result = kernel.step(body, input.release(BIND), state, LEVEL);

    assertThat(result.acted()).isTrue();
    assertThat(result.velocity().z()).isCloseTo(-0.9D, within(1.0E-9D));
    assertThat(result.velocity().y()).isCloseTo(0.1D, within(1.0E-9D));
    assertThat(result.state().cooldownTicks()).isEqualTo(10);
    assertThat(result.cue().id()).isEqualTo(CUE);
  }

  @Test
  void recoilIgnoresTapsGroundShotsAndCooldown() {
    MotionAbility kernel = RangedKernels.recoil(0.9D, 0.1D, false, 10, CUE);
    KernelRig.Body body = new KernelRig.Body();
    KernelRig.Input input = new KernelRig.Input();

    MotionState tapped = draw(kernel, body, input, 1);
    assertThat(kernel.step(body, input.release(BIND), tapped, LEVEL).acted()).isFalse();

    body.onGround = true;
    MotionState grounded = draw(kernel, body, input.idle(), 6);
    assertThat(kernel.step(body, input.release(BIND), grounded, LEVEL).acted()).isFalse();

    body.onGround = false;
    MotionState cooling = draw(kernel, body, input.idle(), 6).withCooldown(5);
    assertThat(kernel.step(body, input.release(BIND), cooling, LEVEL).acted()).isFalse();
  }

  @Test
  void kickOffAWallNeedsContactAndPushesAlongTheNormal() {
    MotionAbility kernel = RangedKernels.recoil(1.0D, 0.0D, true, 0, CUE);
    KernelRig.Body body = new KernelRig.Body();
    KernelRig.Input input = new KernelRig.Input();
    MotionState state = draw(kernel, body, input.hold(VanillaAction.SNEAK), 6).withCharges(1);
    assertThat(kernel.step(body, input.release(BIND), state, LEVEL).acted()).isFalse();

    body.wall = new WallContact(new Vec3(1.0D, 0.0D, 0.0D), 0.1D);
    state = draw(kernel, body, input.idle().hold(VanillaAction.SNEAK), 6).withCharges(1);
    MotionResult result = kernel.step(body, input.release(BIND), state, LEVEL);

    assertThat(result.acted()).isTrue();
    assertThat(result.velocity().x()).isCloseTo(0.6D, within(1.0E-9D));
    assertThat(result.chargeSpend()).isEqualTo(1);
  }

  @Test
  void aWallKickNeedsSneakAndAChargeForEachKickOfAnAirtime() {
    MotionAbility kernel = RangedKernels.recoil(1.0D, 0.35D, true, 10, CUE);
    KernelRig.Body body = new KernelRig.Body();
    body.wall = new WallContact(new Vec3(1.0D, 0.0D, 0.0D), 0.1D);
    KernelRig.Input input = new KernelRig.Input();
    input.look = new Vec3(0.0D, -1.0D, 0.0D);

    MotionState unsneaked = draw(kernel, body, input, 6).withCharges(2);
    assertThat(kernel.step(body, input.release(BIND), unsneaked, LEVEL).acted()).isFalse();

    MotionState state = MotionState.IDLE.withCharges(2);
    int kicks = 0;
    for (int shot = 0; shot < 5; shot++) {
      input.idle().hold(VanillaAction.SNEAK).hold(BIND);
      for (int tick = 0; tick < 12; tick++) {
        state = kernel.step(body, input, state, LEVEL).state();
      }
      MotionResult result = kernel.step(body, input.release(BIND), state, LEVEL);
      state = result.state().withCharges(Math.max(0, result.state().charges() - result.chargeSpend()));
      kicks += result.acted() ? 1 : 0;
    }

    assertThat(kicks).isEqualTo(2);
  }

  @Test
  void disarmedKernelsIgnoreAUseReleaseWithoutALauncher() {
    MotionTuning disarmed = new MotionTuning(1, Map.of(RangedKernels.ARMED, 0D));
    KernelRig.Body body = new KernelRig.Body();
    KernelRig.Input input = new KernelRig.Input();

    MotionAbility recoil = RangedKernels.recoil(0.9D, 0.1D, false, 0, CUE);
    MotionState drawn = draw(recoil, body, input, 6);
    assertThat(recoil.step(body, input.release(BIND), drawn, disarmed).acted()).isFalse();

    MotionAbility hop = RangedKernels.hop(0.8D, 0.5D, 0, CUE);
    MotionState full = draw(hop, body, input.idle(), 25);
    input.look = new Vec3(0.0D, -1.0D, 0.0D);
    assertThat(hop.step(body, input.release(BIND), full, disarmed).acted()).isFalse();
  }

  @Test
  void aUseReleaseThatDrewNoBowLoosesNothing() {
    KernelRig.Body body = new KernelRig.Body();
    body.drawingBow = false;
    KernelRig.Input input = new KernelRig.Input();

    MotionAbility recoil = RangedKernels.recoil(0.9D, 0.1D, false, 0, CUE);
    MotionState held = draw(recoil, body, input, 6);
    assertThat(recoil.step(body, input.release(BIND), held, LEVEL).acted()).isFalse();

    MotionAbility hop = RangedKernels.hop(0.8D, 0.5D, 0, CUE);
    input.look = new Vec3(0.0D, -1.0D, 0.0D);
    MotionState full = draw(hop, body, input.idle(), 25);
    assertThat(hop.step(body, input.release(BIND), full, LEVEL).acted()).isFalse();
  }

  @Test
  void aBowLoweredBeforeTheReleaseLoosesNothing() {
    MotionAbility recoil = RangedKernels.recoil(0.9D, 0.1D, false, 0, CUE);
    KernelRig.Body body = new KernelRig.Body();
    KernelRig.Input input = new KernelRig.Input();
    MotionState drawn = draw(recoil, body, input, 6);

    body.drawingBow = false;
    MotionState lowered = recoil.step(body, input, drawn, LEVEL).state();

    assertThat(recoil.step(body, input.release(BIND), lowered, LEVEL).acted()).isFalse();
  }

  @Test
  void tuningOverridesTheDeclaredSpeed() {
    MotionAbility kernel = RangedKernels.recoil(0.9D, 0.0D, false, 0, CUE);
    KernelRig.Body body = new KernelRig.Body();
    KernelRig.Input input = new KernelRig.Input();
    MotionState state = draw(kernel, body, input, 6);

    MotionResult result = kernel.step(body, input.release(BIND), state, new MotionTuning(2, Map.of("speed", 2.0D)));

    assertThat(result.velocity().z()).isCloseTo(-2.0D, within(1.0E-9D));
  }

  @Test
  void hopNeedsAFullDrawAimedDown() {
    MotionAbility kernel = RangedKernels.hop(1.2D, 0.8D, 0, CUE);
    KernelRig.Body body = new KernelRig.Body();
    body.velocity = new Vec3(0.1D, -0.5D, 0.0D);
    KernelRig.Input input = new KernelRig.Input();
    input.look = new Vec3(0.0D, -1.0D, 0.0D);

    MotionState half = draw(kernel, body, input, 10);
    assertThat(kernel.step(body, input.release(BIND), half, LEVEL).acted()).isFalse();

    MotionState full = draw(kernel, body, input.idle(), 25);
    MotionResult result = kernel.step(body, input.release(BIND), full, LEVEL);
    assertThat(result.acted()).isTrue();
    assertThat(result.velocity().y()).isCloseTo(1.2D, within(1.0E-9D));
    assertThat(result.velocity().x()).isCloseTo(0.1D, within(1.0E-9D));

    input.look = new Vec3(0.0D, -0.2D, 0.98D);
    MotionState level = draw(kernel, body, input.idle(), 25);
    assertThat(kernel.step(body, input.release(BIND), level, LEVEL).acted()).isFalse();
  }

  @Test
  void airDrawSlowsTheFallWithinItsBudget() {
    MotionAbility kernel = RangedKernels.airDraw(0.3D, 0.2D, 5);
    KernelRig.Body body = new KernelRig.Body();
    body.velocity = new Vec3(0.0D, -0.6D, 0.0D);
    KernelRig.Input input = new KernelRig.Input().hold(BIND);

    MotionResult first = kernel.step(body, input, MotionState.IDLE, LEVEL);
    assertThat(first.gravityScale()).isEqualTo(0.3D);
    assertThat(first.velocity().y()).isCloseTo(-0.2D, within(1.0E-9D));

    MotionState state = first.state();
    for (int tick = 0; tick < 6; tick++) {
      state = kernel.step(body, input, state, LEVEL).state();
    }
    MotionResult spent = kernel.step(body, input, state, LEVEL);
    assertThat(spent.gravityScale()).isEqualTo(1.0D);
    assertThat(spent.velocity()).isNull();

    body.onGround = true;
    assertThat(kernel.step(body, input, MotionState.IDLE, LEVEL).gravityScale()).isEqualTo(1.0D);
  }
}

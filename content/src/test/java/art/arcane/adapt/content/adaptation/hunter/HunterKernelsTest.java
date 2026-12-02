package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.adaptation.ranged.KernelRig;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class HunterKernelsTest {
  private static final Id CUE = Id.adapt("hunter/test_cue");
  private static final MotionTuning TUNING = new MotionTuning(1, Map.of("base", 0.3D, "max", 0.4D, "accel", 0.05D,
      "brake", 0.1D, "stop", 0.05D, "duration", 4.0D));

  @Test
  void burstWaitsForAChargeThenRunsAlongTheInput() {
    MotionAbility kernel = HunterKernels.burst(CUE);
    KernelRig.Body body = new KernelRig.Body();
    body.velocity = new Vec3(0.0D, -0.1D, 0.0D);
    KernelRig.Input input = new KernelRig.Input();
    input.forward = 1.0F;

    assertThat(kernel.step(body, input, MotionState.IDLE, TUNING).acted()).isFalse();

    MotionResult start = kernel.step(body, input, MotionState.IDLE.withCharges(1), TUNING);
    assertThat(start.acted()).isTrue();
    assertThat(start.cue().id()).isEqualTo(CUE);
    assertThat(start.state().charges()).isZero();
    assertThat(start.velocity().z()).isCloseTo(0.35D, within(1.0E-9D));
    assertThat(start.velocity().y()).isCloseTo(-0.1D, within(1.0E-9D));

    MotionResult next = kernel.step(body, input, start.state(), TUNING);
    MotionResult capped = kernel.step(body, input, next.state(), TUNING);
    assertThat(capped.velocity().z()).isCloseTo(0.4D, within(1.0E-9D));
    assertThat(capped.cue()).isNull();
  }

  @Test
  void burstBrakesWithoutInputAndEndsOnTime() {
    MotionAbility kernel = HunterKernels.burst(CUE);
    KernelRig.Body body = new KernelRig.Body();
    KernelRig.Input input = new KernelRig.Input();
    input.forward = 1.0F;
    MotionState state = kernel.step(body, input, MotionState.IDLE.withCharges(1), TUNING).state();

    input.forward = 0.0F;
    MotionResult braking = kernel.step(body, input, state, TUNING);
    assertThat(braking.velocity().z()).isCloseTo(0.25D, within(1.0E-9D));

    input.forward = 1.0F;
    MotionState running = braking.state();
    for (int tick = 0; tick < 4; tick++) {
      running = kernel.step(body, input, running, TUNING).state();
    }
    assertThat(kernel.step(body, input, running, TUNING).acted()).isFalse();
  }

  @Test
  void strafeHeadsLeftOfTheLook() {
    KernelRig.Input input = new KernelRig.Input();
    input.strafe = 1.0F;
    Vec3 heading = HunterKernels.heading(input);
    assertThat(heading.x()).isCloseTo(1.0D, within(1.0E-9D));
    assertThat(heading.z()).isCloseTo(0.0D, within(1.0E-9D));
  }

  @Test
  void leapGoesAlongTheKnockbackOrAwayFromTheLook() {
    MotionAbility kernel = HunterKernels.armedImpulse(HunterKernels.Aim.AWAY_FROM_HIT, CUE);
    KernelRig.Body body = new KernelRig.Body();
    KernelRig.Input input = new KernelRig.Input();
    MotionTuning tuning = new MotionTuning(1, Map.of("speed", 1.0D, "lift", 0.2D));

    MotionResult away = kernel.step(body, input, MotionState.IDLE.withCharges(1), tuning);
    assertThat(away.velocity().z()).isCloseTo(-1.0D, within(1.0E-9D));
    assertThat(away.velocity().y()).isCloseTo(0.2D, within(1.0E-9D));
    assertThat(away.state().charges()).isZero();

    body.velocity = new Vec3(0.3D, 0.1D, 0.0D);
    MotionResult knocked = kernel.step(body, input, MotionState.IDLE.withCharges(1), tuning);
    assertThat(knocked.velocity().x()).isCloseTo(1.0D, within(1.0E-9D));
    assertThat(knocked.velocity().y()).isCloseTo(0.3D, within(1.0E-9D));

    assertThat(kernel.step(body, input, MotionState.IDLE, tuning).acted()).isFalse();
  }

  @Test
  void swimBurstNeedsWater() {
    MotionAbility kernel = HunterKernels.armedImpulse(HunterKernels.Aim.SWIM, CUE);
    KernelRig.Body body = new KernelRig.Body();
    KernelRig.Input input = new KernelRig.Input();
    MotionTuning tuning = new MotionTuning(1, Map.of("speed", 1.0D));
    MotionState armed = MotionState.IDLE.withCharges(1);

    MotionResult dry = kernel.step(body, input, armed, tuning);
    assertThat(dry.acted()).isFalse();
    assertThat(dry.state().charges()).isZero();

    body.fluid = MotionBody.Fluid.WATER;
    assertThat(kernel.step(body, input, armed, tuning).velocity().z()).isCloseTo(1.0D, within(1.0E-9D));
  }

  @Test
  void targetLungeSteersAtTheTunedPoint() {
    MotionAbility kernel = HunterKernels.armedImpulse(HunterKernels.Aim.TARGET, CUE);
    KernelRig.Body body = new KernelRig.Body();
    KernelRig.Input input = new KernelRig.Input();
    input.look = new Vec3(1.0D, 0.0D, 0.0D);
    MotionState armed = MotionState.IDLE.withCharges(1);

    assertThat(kernel.step(body, input, armed, MotionTuning.ofLevel(1)).acted()).isFalse();

    MotionTuning tuning = new MotionTuning(1, Map.of("speed", 1.0D, "target", 1.0D, "tx", 1.0D, "ty", 0.0D,
        "tz", 0.0D));
    MotionResult lunge = kernel.step(body, input, armed, tuning);
    assertThat(lunge.velocity().x()).isCloseTo(1.0D, within(1.0E-9D));
  }
}

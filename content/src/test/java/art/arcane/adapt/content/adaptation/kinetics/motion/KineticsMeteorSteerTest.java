package art.arcane.adapt.content.adaptation.kinetics.motion;

import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.adaptation.agility.motion.KernelFakes;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class KineticsMeteorSteerTest {
  @Test
  void aSteeredDiveGainsSidewaysSpeedUpToTheCap() {
    MotionAbility kernel = KineticsKernels.meteor();
    KernelFakes.Body body = new KernelFakes.Body();
    body.onGround = false;
    body.velocity = new Vec3(0.0D, -1.0D, 0.0D);
    MotionTuning steer = new MotionTuning(1, Map.of("steerX", 0.2D, "steerZ", 0.0D, "steerCap", 0.5D));

    MotionResult first = kernel.step(body, new KernelFakes.Input(), MotionState.IDLE.withCharges(1), steer);
    body.velocity = new Vec3(0.45D, -1.0D, 0.0D);
    MotionResult capped = kernel.step(body, new KernelFakes.Input(), first.state(), steer);

    assertThat(first.velocity().x()).isCloseTo(0.2D, within(1.0E-9D));
    assertThat(capped.velocity().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void anUnsteeredDiveKeepsItsSidewaysSpeed() {
    MotionAbility kernel = KineticsKernels.meteor();
    KernelFakes.Body body = new KernelFakes.Body();
    body.onGround = false;
    body.velocity = new Vec3(0.9D, -1.0D, 0.3D);

    MotionResult dive = kernel.step(body, new KernelFakes.Input(), MotionState.IDLE.withCharges(1), MotionTuning.ofLevel(1));

    assertThat(dive.velocity().x()).isCloseTo(0.9D, within(1.0E-9D));
    assertThat(dive.velocity().z()).isCloseTo(0.3D, within(1.0E-9D));
  }
}

package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.mutation.pairs.KernelFakes;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SpringboardKernelTest {
  private static final MotionTuning TUNING = new MotionTuning(1, Map.of("bounce", 1.2D, "carry", 0.5D));
  private final SpringboardKernel kernel = new SpringboardKernel();

  @Test
  void bouncesALandingBodyOnACharge() {
    MotionResult result = kernel.step(KernelFakes.body(new Vec3(0.4D, -0.8D, -0.2D), false, 0.2D), KernelFakes.IDLE,
        MotionState.IDLE.withCharges(1), TUNING);

    assertThat(result.acted()).isTrue();
    assertThat(result.chargeSpend()).isEqualTo(1);
    assertThat(result.velocity()).isEqualTo(new Vec3(0.2D, 1.2D, -0.1D));
  }

  @Test
  void bouncesABodyAlreadyOnTheGolem() {
    MotionResult result = kernel.step(KernelFakes.body(Vec3.ZERO, true, 0.0D), KernelFakes.IDLE, MotionState.IDLE.withCharges(1), TUNING);

    assertThat(result.acted()).isTrue();
    assertThat(result.velocity().y()).isEqualTo(1.2D);
  }

  @Test
  void leavesARisingBody() {
    MotionResult result = kernel.step(KernelFakes.body(new Vec3(0.0D, 0.5D, 0.0D), false, 2.0D), KernelFakes.IDLE,
        MotionState.IDLE.withCharges(1), TUNING);

    assertThat(result.acted()).isFalse();
  }

  @Test
  void needsACharge() {
    MotionResult result = kernel.step(KernelFakes.body(new Vec3(0.0D, -0.8D, 0.0D), false, 0.2D), KernelFakes.IDLE, MotionState.IDLE, TUNING);

    assertThat(result.acted()).isFalse();
  }
}

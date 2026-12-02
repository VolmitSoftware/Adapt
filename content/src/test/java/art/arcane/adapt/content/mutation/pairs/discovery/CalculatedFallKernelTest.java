package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.mutation.pairs.KernelFakes;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CalculatedFallKernelTest {
  private static final MotionTuning TUNING = new MotionTuning(1, Map.of("minFallSpeed", 0.9D));
  private final CalculatedFallKernel kernel = new CalculatedFallKernel();

  @Test
  void softensADeepFallJustAboveTheFloor() {
    MotionResult result = kernel.step(KernelFakes.body(new Vec3(0.2D, -1.4D, 0.0D), false, 1.0D), KernelFakes.IDLE,
        MotionState.IDLE.withCharges(1), TUNING);

    assertThat(result.acted()).isTrue();
    assertThat(result.chargeSpend()).isEqualTo(1);
    assertThat(result.velocity().y()).isEqualTo(-0.1D);
    assertThat(result.velocity().x()).isEqualTo(0.2D);
    assertThat(result.state().cooldownTicks()).isPositive();
  }

  @Test
  void leavesAFallHighAboveTheFloor() {
    MotionResult result = kernel.step(KernelFakes.body(new Vec3(0.0D, -1.4D, 0.0D), false, 8.0D), KernelFakes.IDLE,
        MotionState.IDLE.withCharges(1), TUNING);

    assertThat(result.acted()).isFalse();
  }

  @Test
  void leavesASlowFall() {
    MotionResult result = kernel.step(KernelFakes.body(new Vec3(0.0D, -0.4D, 0.0D), false, 1.0D), KernelFakes.IDLE,
        MotionState.IDLE.withCharges(1), TUNING);

    assertThat(result.acted()).isFalse();
  }

  @Test
  void needsAChargeAndNoCooldown() {
    MotionResult empty = kernel.step(KernelFakes.body(new Vec3(0.0D, -1.4D, 0.0D), false, 1.0D), KernelFakes.IDLE,
        MotionState.IDLE, TUNING);
    MotionResult cooling = kernel.step(KernelFakes.body(new Vec3(0.0D, -1.4D, 0.0D), false, 1.0D), KernelFakes.IDLE,
        MotionState.IDLE.withCharges(1).withCooldown(5), TUNING);

    assertThat(empty.acted()).isFalse();
    assertThat(cooling.acted()).isFalse();
  }

  @Test
  void leavesABodyInWater() {
    MotionResult result = kernel.step(KernelFakes.swimming(new Vec3(0.0D, -1.4D, 0.0D)), KernelFakes.IDLE,
        MotionState.IDLE.withCharges(1), TUNING);

    assertThat(result.acted()).isFalse();
  }
}

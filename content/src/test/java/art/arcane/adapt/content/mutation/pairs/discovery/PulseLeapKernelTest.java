package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.mutation.pairs.KernelFakes;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;

class PulseLeapKernelTest {
  private static final MotionTuning TUNING = new MotionTuning(1, Map.of("dirX", 3.0D, "dirZ", 4.0D, "speed", 1.0D,
      "lift", 0.6D, "gravityCut", 0.6D, "maxHangTicks", 40.0D));
  private final PulseLeapKernel kernel = new PulseLeapKernel();

  @Test
  void launchesAlongTheTunedBearingOnACharge() {
    MotionResult result = kernel.step(KernelFakes.body(Vec3.ZERO, true, 0.0D), KernelFakes.IDLE, MotionState.IDLE.withCharges(1), TUNING);

    assertThat(result.acted()).isTrue();
    assertThat(result.chargeSpend()).isEqualTo(1);
    assertThat(result.velocity().x()).isCloseTo(0.6D, offset(1.0E-9D));
    assertThat(result.velocity().z()).isCloseTo(0.8D, offset(1.0E-9D));
    assertThat(result.velocity().y()).isEqualTo(0.6D);
    assertThat(result.state().phase()).isEqualTo(PulseLeapKernel.HANG);
    assertThat(result.gravityScale()).isCloseTo(0.4D, offset(1.0E-9D));
  }

  @Test
  void doesNothingWithoutACharge() {
    MotionResult result = kernel.step(KernelFakes.body(Vec3.ZERO, true, 0.0D), KernelFakes.IDLE, MotionState.IDLE, TUNING);

    assertThat(result.acted()).isFalse();
    assertThat(result.velocity()).isNull();
  }

  @Test
  void hangsWithCutGravityUntilLanding() {
    MotionState hanging = MotionState.IDLE.enter(PulseLeapKernel.HANG, Vec3.ZERO);
    MotionResult airborne = kernel.step(KernelFakes.body(new Vec3(0.0D, -0.1D, 0.0D), false, 3.0D), KernelFakes.IDLE, hanging, TUNING);
    assertThat(airborne.state().phase()).isEqualTo(PulseLeapKernel.HANG);
    assertThat(airborne.gravityScale()).isCloseTo(0.4D, offset(1.0E-9D));

    MotionState settled = new MotionState(0, 0, PulseLeapKernel.HANG, 5, Vec3.ZERO);
    MotionResult landed = kernel.step(KernelFakes.body(Vec3.ZERO, true, 0.0D), KernelFakes.IDLE, settled, TUNING);
    assertThat(landed.state().phase()).isZero();
    assertThat(landed.gravityScale()).isEqualTo(1.0D);
  }

  @Test
  void endsAHangThatOutlastsTheLimit() {
    MotionState stuck = new MotionState(0, 0, PulseLeapKernel.HANG, 40, Vec3.ZERO);
    MotionResult result = kernel.step(KernelFakes.body(Vec3.ZERO, false, -1.0D), KernelFakes.IDLE, stuck, TUNING);

    assertThat(result.state().phase()).isZero();
  }

  @Test
  void ignoresAZeroBearing() {
    MotionTuning flat = new MotionTuning(1, Map.of("dirX", 0.0D, "dirZ", 0.0D));
    MotionResult result = kernel.step(KernelFakes.body(Vec3.ZERO, true, 0.0D), KernelFakes.IDLE, MotionState.IDLE.withCharges(1), flat);

    assertThat(result.acted()).isFalse();
    assertThat(result.state().charges()).isEqualTo(1);
  }
}

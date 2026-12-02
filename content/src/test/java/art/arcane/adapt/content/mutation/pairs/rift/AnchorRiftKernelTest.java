package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.mutation.pairs.KernelFakes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;

class AnchorRiftKernelTest {
  private static final Id DESCENT = Id.adapt("rift/descent");
  private static final MotionTuning TUNING = new MotionTuning(1, Map.of(AnchorRiftKernel.ACCEL, 0.35D,
      AnchorRiftKernel.TERMINAL, 1.0D, AnchorRiftKernel.GRAVITY, 1.6D));
  private final AnchorRiftKernel kernel = new AnchorRiftKernel(DESCENT);

  @Test
  void descentInTheAirWithAChargeStartsTheDive() {
    MotionResult result = kernel.step(KernelFakes.body(new Vec3(0D, 0.1D, 0D), false, -1D), pressing(DESCENT),
        MotionState.IDLE.withCharges(1), TUNING);

    assertThat(result.acted()).isTrue();
    assertThat(result.state().phase()).isEqualTo(AnchorRiftKernel.DIVING);
    assertThat(result.state().charges()).isZero();
    assertThat(result.velocity().y()).isCloseTo(-0.35D, offset(1.0E-9D));
    assertThat(result.cue().id()).isEqualTo(AnchorRiftKernel.CUE);
  }

  @Test
  void noChargeOrGroundMeansNoDive() {
    assertThat(kernel.step(KernelFakes.body(Vec3.ZERO, false, -1D), pressing(DESCENT), MotionState.IDLE, TUNING)
        .acted()).isFalse();
    assertThat(kernel.step(KernelFakes.body(Vec3.ZERO, true, 0D), pressing(DESCENT), MotionState.IDLE.withCharges(1),
        TUNING).acted()).isFalse();
  }

  @Test
  void diveAcceleratesToTerminalAndEndsOnLanding() {
    MotionState diving = MotionState.IDLE.enter(AnchorRiftKernel.DIVING, Vec3.ZERO);
    MotionResult falling = kernel.step(KernelFakes.body(new Vec3(0D, -0.9D, 0D), false, -1D), KernelFakes.IDLE, diving,
        TUNING);
    assertThat(falling.velocity().y()).isCloseTo(-1.0D, offset(1.0E-9D));
    assertThat(falling.gravityScale()).isCloseTo(1.6D, offset(1.0E-9D));

    MotionResult landed = kernel.step(KernelFakes.body(Vec3.ZERO, true, 0D), KernelFakes.IDLE, diving, TUNING);
    assertThat(landed.acted()).isFalse();
    assertThat(landed.state().phase()).isZero();
  }

  private static MotionInput pressing(Id binding) {
    return new MotionInput() {
      @Override
      public boolean down(VanillaAction action) {
        return false;
      }

      @Override
      public boolean pressed(VanillaAction action) {
        return false;
      }

      @Override
      public boolean released(VanillaAction action) {
        return false;
      }

      @Override
      public boolean down(Id id) {
        return binding.equals(id);
      }

      @Override
      public boolean pressed(Id id) {
        return binding.equals(id);
      }

      @Override
      public boolean released(Id id) {
        return false;
      }

      @Override
      public float forward() {
        return 0.0F;
      }

      @Override
      public float strafe() {
        return 0.0F;
      }

      @Override
      public Vec3 look() {
        return new Vec3(0.0D, 0.0D, 1.0D);
      }

      @Override
      public long tick() {
        return 0L;
      }
    };
  }
}

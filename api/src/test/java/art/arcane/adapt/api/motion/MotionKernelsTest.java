package art.arcane.adapt.api.motion;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class MotionKernelsTest {
  private static final Id DASH = Id.adapt("agility/dash");
  private static final ImpulseSpec SPEC = new ImpulseSpec(DASH, 1.0D, 0.25D, ImpulseSpec.Where.AIR, 20, 1, null);

  @Test
  void aPressInTheAirPushesAlongTheLookAndSpendsACharge() {
    MotionResult result = MotionKernels.impulseOnInput(SPEC).step(new Body(false), new Input(true),
        MotionState.IDLE.withCharges(1), MotionTuning.ofLevel(1));

    assertThat(result.acted()).isTrue();
    assertThat(result.velocity()).isEqualTo(new Vec3(1.0D, 0.25D, 0.0D));
    assertThat(result.chargeSpend()).isEqualTo(1);
    assertThat(result.state().cooldownTicks()).isEqualTo(20);
  }

  @Test
  void theTuningOverridesTheSpeed() {
    MotionResult result = MotionKernels.impulseOnInput(SPEC).step(new Body(false), new Input(true),
        MotionState.IDLE.withCharges(1), new MotionTuning(2, Map.of("speed", 2.0D)));

    assertThat(result.velocity()).isEqualTo(new Vec3(2.0D, 0.25D, 0.0D));
  }

  @Test
  void nothingHappensOnTheGroundOnCooldownWithoutChargesOrWithoutAPress() {
    MotionAbility kernel = MotionKernels.impulseOnInput(SPEC);
    MotionState ready = MotionState.IDLE.withCharges(1);

    assertThat(kernel.step(new Body(true), new Input(true), ready, MotionTuning.ofLevel(1)).acted()).isFalse();
    assertThat(kernel.step(new Body(false), new Input(true), ready.withCooldown(5), MotionTuning.ofLevel(1)).acted())
        .isFalse();
    assertThat(kernel.step(new Body(false), new Input(true), MotionState.IDLE, MotionTuning.ofLevel(1)).acted())
        .isFalse();
    assertThat(kernel.step(new Body(false), new Input(false), ready, MotionTuning.ofLevel(1)).acted()).isFalse();
  }

  @Test
  void theCooldownCountsDownWhileIdle() {
    MotionResult result = MotionKernels.impulseOnInput(SPEC).step(new Body(false), new Input(false),
        MotionState.IDLE.withCooldown(5), MotionTuning.ofLevel(1));

    assertThat(result.state().cooldownTicks()).isEqualTo(4);
  }

  private record Input(boolean dashPressed) implements MotionInput {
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
    public boolean down(Id binding) {
      return dashPressed && binding.equals(DASH);
    }

    @Override
    public boolean pressed(Id binding) {
      return dashPressed && binding.equals(DASH);
    }

    @Override
    public boolean released(Id binding) {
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
      return new Vec3(1.0D, 0.0D, 0.0D);
    }

    @Override
    public long tick() {
      return 0L;
    }
  }

  private record Body(boolean onGround) implements MotionBody {
    @Override
    public Vec3 position() {
      return Vec3.ZERO;
    }

    @Override
    public Vec3 velocity() {
      return Vec3.ZERO;
    }

    @Override
    public boolean sprinting() {
      return false;
    }

    @Override
    public Fluid fluid() {
      return Fluid.NONE;
    }

    @Override
    public Pose pose() {
      return Pose.STANDING;
    }

    @Override
    public double width() {
      return 0.6D;
    }

    @Override
    public double height() {
      return 1.8D;
    }

    @Override
    public Orientation orientation() {
      return Orientation.WORLD;
    }

    @Override
    public Optional<WallContact> wallContact(double reach) {
      return Optional.empty();
    }

    @Override
    public Id blockAt(double dx, double dy, double dz) {
      return Id.minecraft("air");
    }

    @Override
    public boolean collides(double dx, double dy, double dz) {
      return false;
    }

    @Override
    public double ledgeBelow(double maxDrop) {
      return -1.0D;
    }
  }
}

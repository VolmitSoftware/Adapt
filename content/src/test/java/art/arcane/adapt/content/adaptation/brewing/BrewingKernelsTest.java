package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.motion.Orientation;
import art.arcane.adapt.api.motion.WallContact;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class BrewingKernelsTest {
  @Test
  void aTurnAfterTheServerCheckDoesNotRedirectTheBlink() {
    MotionAbility blink = BrewingKernels.blink(6D, 3);
    MotionTuning fixed = new MotionTuning(1, Map.of("aimX", 0D, "aimY", 0D, "aimZ", 1D, "distance", 9D));
    MotionResult first = blink.step(body(Vec3.ZERO, true, false), input(), MotionState.IDLE.withCharges(1), fixed);
    assertThat(first.velocity()).isEqualTo(new Vec3(0D, 0D, 3D));
  }

  @Test
  void aCloudBouncesOnlyALandingAfterAFastFall() {
    MotionAbility spring = BrewingKernels.springOnLanding(0.25D, 0.9D);
    MotionResult slow = spring.step(body(new Vec3(0.0D, -0.1D, 0.0D), false, false), input(), MotionState.IDLE,
        MotionTuning.ofLevel(1));
    MotionResult fast = spring.step(body(new Vec3(0.0D, -1.0D, 0.0D), false, false), input(), MotionState.IDLE,
        MotionTuning.ofLevel(1));
    MotionResult landed = spring.step(body(Vec3.ZERO, true, false), input(), fast.state(),
        new MotionTuning(1, Map.of("bounce", 1.3D)));

    assertThat(slow.state().phase()).isZero();
    assertThat(fast.state().phase()).isEqualTo(BrewingKernels.FALLING);
    assertThat(landed.acted()).isTrue();
    assertThat(landed.velocity().y()).isEqualTo(1.3D);
    assertThat(landed.state().phase()).isZero();
  }

  @Test
  void aChargeBlinksAlongTheLookWithoutGravityThenCarriesALittle() {
    MotionAbility blink = BrewingKernels.blink(6.0D, 3);
    MotionResult idle = blink.step(body(Vec3.ZERO, true, false), input(), MotionState.IDLE, MotionTuning.ofLevel(1));
    MotionResult first = blink.step(body(Vec3.ZERO, true, false), input(), MotionState.IDLE.withCharges(1),
        MotionTuning.ofLevel(1));
    MotionState state = first.state();
    MotionResult last = null;
    for (int tick = 0; tick < 3; tick++) {
      last = blink.step(body(Vec3.ZERO, false, false), input(), state, MotionTuning.ofLevel(1));
      state = last.state();
    }

    assertThat(idle.acted()).isFalse();
    assertThat(first.acted()).isTrue();
    assertThat(first.chargeSpend()).isEqualTo(1);
    assertThat(first.velocity().x()).isEqualTo(2.0D);
    assertThat(first.gravityScale()).isZero();
    assertThat(last.state().phase()).isZero();
    assertThat(last.velocity().x()).isEqualTo(0.2D);
    assertThat(last.state().cooldownTicks()).isPositive();
  }

  @Test
  void aWallEndsTheBlinkEarly() {
    MotionAbility blink = BrewingKernels.blink(6.0D, 3);
    MotionState blinking = MotionState.IDLE.enter(BrewingKernels.BLINKING, new Vec3(1.0D, 0.0D, 0.0D));
    MotionResult hit = blink.step(body(Vec3.ZERO, false, true), input(), blinking, MotionTuning.ofLevel(1));

    assertThat(hit.state().phase()).isZero();
  }

  @Test
  void aJumpFromTheFloorLiftsAndKeepsSidewaysMotion() {
    MotionAbility lift = BrewingKernels.liftOnJump(1.1D, 10);
    MotionTuning tuning = new MotionTuning(1, Map.of("lift", 0.9D));
    MotionResult standing = lift.step(body(new Vec3(0.2D, 0.0D, 0.0D), true, false), input(), MotionState.IDLE, tuning);
    MotionResult airborne = lift.step(body(new Vec3(0.2D, -0.3D, 0.0D), false, false), input(true), MotionState.IDLE,
        tuning);
    MotionResult jumped = lift.step(body(new Vec3(0.2D, 0.0D, 0.0D), true, false), input(true), MotionState.IDLE, tuning);

    assertThat(standing.acted()).isFalse();
    assertThat(airborne.acted()).isFalse();
    assertThat(jumped.acted()).isTrue();
    assertThat(jumped.velocity().y()).isEqualTo(0.9D);
    assertThat(jumped.velocity().x()).isEqualTo(0.2D);
    assertThat(jumped.state().cooldownTicks()).isEqualTo(10);
  }

  private static MotionBody body(Vec3 velocity, boolean onGround, boolean blocked) {
    return new MotionBody() {
      @Override
      public Vec3 position() {
        return Vec3.ZERO;
      }

      @Override
      public Vec3 velocity() {
        return velocity;
      }

      @Override
      public boolean onGround() {
        return onGround;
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
        return blocked;
      }

      @Override
      public double ledgeBelow(double maxDrop) {
        return -1.0D;
      }
    };
  }

  private static MotionInput input() {
    return input(false);
  }

  private static MotionInput input(boolean jump) {
    return new MotionInput() {
      @Override
      public boolean down(VanillaAction action) {
        return false;
      }

      @Override
      public boolean pressed(VanillaAction action) {
        return jump && action == VanillaAction.JUMP;
      }

      @Override
      public boolean released(VanillaAction action) {
        return false;
      }

      @Override
      public boolean down(Id binding) {
        return false;
      }

      @Override
      public boolean pressed(Id binding) {
        return false;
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
    };
  }
}

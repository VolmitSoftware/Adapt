package art.arcane.adapt.content.adaptation.nether;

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
import static org.assertj.core.api.Assertions.within;

class NetherKernelsTest {
  private static final Id BINDING = Id.adapt("nether/test");
  private static final Id CUE = Id.adapt("nether/cue");
  private static final Id LAVA = Id.minecraft("lava");
  private static final Id AIR = Id.minecraft("air");
  private static final MotionState IDLE = new MotionState(0, 0, 0, 0, Vec3.ZERO);
  private static final MotionState ARMED = new MotionState(1, 0, 0, 0, Vec3.ZERO);

  @Test
  void lavaSwimDrivesAlongTheLookOnlyInLava() {
    MotionAbility swim = NetherKernels.lavaSwim(BINDING);
    MotionTuning tuning = new MotionTuning(1, Map.of("speed", 0.2D, "sprint", 2D, "buoyancy", 0.1D));

    MotionResult dry = swim.step(body(MotionBody.Fluid.NONE, Vec3.ZERO, false, AIR), input(false, new Vec3(1, 0, 0)),
        IDLE, tuning);
    MotionResult swimming = swim.step(body(MotionBody.Fluid.LAVA, Vec3.ZERO, false, LAVA),
        input(false, new Vec3(1, 0, 0)), IDLE, tuning);
    MotionResult sprinting = swim.step(body(MotionBody.Fluid.LAVA, Vec3.ZERO, false, LAVA),
        input(true, new Vec3(1, 0, 0)), IDLE, tuning);

    assertThat(dry.acted()).isFalse();
    assertThat(swimming.velocity().x()).isCloseTo(0.2D, within(1.0E-9));
    assertThat(swimming.gravityScale()).isEqualTo(1D);
    assertThat(sprinting.velocity().x()).isCloseTo(0.4D, within(1.0E-9));
    assertThat(sprinting.holdPose()).isEqualTo(Pose.SWIMMING);
  }

  @Test
  void anIdleLavaSwimmerKeepsItsVelocityAndSinksUnderScaledGravity() {
    MotionTuning tuning = new MotionTuning(1, Map.of("speed", 0.2D, "sprint", 2D, "buoyancy", 0.1D));
    Vec3 drift = new Vec3(0.05D, -0.04D, 0D);

    MotionResult idle = NetherKernels.lavaSwim(BINDING).step(body(MotionBody.Fluid.LAVA, drift, false, LAVA),
        input(false, Vec3.ZERO), IDLE, tuning);

    assertThat(idle.velocity()).isEqualTo(drift);
    assertThat(idle.gravityScale()).isCloseTo(0.1D, within(1.0E-9));
  }

  @Test
  void lavaSkateCarvesTowardTheLookAndJumps() {
    MotionAbility skate = NetherKernels.lavaSkate(CUE);
    MotionTuning tuning = new MotionTuning(1, Map.of("speed", 0.4D, "carve", 0.5D, "jumpLift", 0.7D));

    MotionResult carving = skate.step(body(MotionBody.Fluid.NONE, Vec3.ZERO, true, LAVA),
        input(false, new Vec3(1, 0, 0)), IDLE, tuning);
    MotionResult jumping = skate.step(body(MotionBody.Fluid.NONE, Vec3.ZERO, true, LAVA),
        input(true, new Vec3(1, 0, 0)), IDLE, tuning);
    MotionResult ground = skate.step(body(MotionBody.Fluid.NONE, Vec3.ZERO, true, AIR),
        input(false, new Vec3(1, 0, 0)), IDLE, tuning);

    assertThat(carving.velocity().x()).isCloseTo(0.2D, within(1.0E-9));
    assertThat(jumping.velocity().y()).isCloseTo(0.7D, within(1.0E-9));
    assertThat(jumping.cue().id()).isEqualTo(CUE);
    assertThat(ground.acted()).isFalse();
  }

  @Test
  void armedImpulseFiresOncePerCharge() {
    MotionAbility impulse = NetherKernels.armedImpulse(CUE);
    MotionTuning flat = new MotionTuning(1, Map.of("speed", 1D, "lift", 0.5D, "flat", 1D));

    MotionResult unarmed = impulse.step(body(MotionBody.Fluid.NONE, Vec3.ZERO, false, AIR),
        input(false, new Vec3(0, -1, 1)), IDLE, flat);
    MotionResult armed = impulse.step(body(MotionBody.Fluid.NONE, Vec3.ZERO, false, AIR),
        input(false, new Vec3(0, -1, 1)), ARMED, flat);

    assertThat(unarmed.acted()).isFalse();
    assertThat(armed.chargeSpend()).isEqualTo(1);
    assertThat(armed.velocity().z()).isCloseTo(1D, within(1.0E-9));
    assertThat(armed.velocity().y()).isCloseTo(0.5D, within(1.0E-9));
  }

  @Test
  void aTurnBeforeTheFirstTickCannotRedirectACheckedStep() {
    MotionTuning step = new MotionTuning(1, Map.of("distance", 9D, "ticks", 3D, "flat", 1D, "aimX", 0D, "aimZ", 9D));
    MotionResult start = NetherKernels.blink(CUE).step(body(MotionBody.Fluid.NONE, Vec3.ZERO, true, AIR),
        input(false, new Vec3(-1D, 0D, 0D)), ARMED, step);
    assertThat(start.velocity().x()).isZero();
    assertThat(start.velocity().z()).isCloseTo(3D, within(1.0E-9));
  }

  @Test
  void blinkCoversItsDistanceWithoutGravity() {
    MotionAbility blink = NetherKernels.blink(CUE);
    MotionTuning tuning = new MotionTuning(1, Map.of("distance", 6D, "ticks", 3D));

    MotionResult start = blink.step(body(MotionBody.Fluid.NONE, Vec3.ZERO, true, AIR),
        input(false, new Vec3(1, 0, 0)), ARMED, tuning);
    MotionResult middle = blink.step(body(MotionBody.Fluid.NONE, Vec3.ZERO, false, AIR),
        input(false, new Vec3(0, 0, 1)), start.state(), tuning);

    assertThat(start.velocity().x()).isCloseTo(2D, within(1.0E-9));
    assertThat(start.gravityScale()).isZero();
    assertThat(middle.velocity().x()).isCloseTo(2D, within(1.0E-9));
    assertThat(middle.velocity().z()).isZero();
  }

  private static MotionBody body(MotionBody.Fluid fluid, Vec3 velocity, boolean ground, Id below) {
    Pose pose = Pose.STANDING;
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
        return ground;
      }

      @Override
      public boolean sprinting() {
        return true;
      }

      @Override
      public Fluid fluid() {
        return fluid;
      }

      @Override
      public Pose pose() {
        return pose;
      }

      @Override
      public double width() {
        return 0.6D;
      }

      @Override
      public double height() {
        return 0.6D;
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
        return below;
      }

      @Override
      public boolean collides(double dx, double dy, double dz) {
        return false;
      }

      @Override
      public double ledgeBelow(double maxDrop) {
        return 0D;
      }
    };
  }

  private static MotionInput input(boolean pressed, Vec3 look) {
    return new MotionInput() {
      @Override
      public boolean down(VanillaAction action) {
        return false;
      }

      @Override
      public boolean pressed(VanillaAction action) {
        return pressed && action == VanillaAction.JUMP;
      }

      @Override
      public boolean released(VanillaAction action) {
        return false;
      }

      @Override
      public boolean down(Id binding) {
        return pressed && BINDING.equals(binding);
      }

      @Override
      public boolean pressed(Id binding) {
        return pressed && BINDING.equals(binding);
      }

      @Override
      public boolean released(Id binding) {
        return false;
      }

      @Override
      public float forward() {
        return 1F;
      }

      @Override
      public float strafe() {
        return 0F;
      }

      @Override
      public Vec3 look() {
        return look;
      }

      @Override
      public long tick() {
        return 0L;
      }
    };
  }
}

package art.arcane.adapt.content.adaptation.axe;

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

class AxeKernelsTest {
  private static final Id BIND = Id.adapt("axes/test");
  private static final Id CUE = Id.adapt("axes/test_land");

  @Test
  void aHeldDiveSpeedsTheFallUpToTerminal() {
    MotionAbility dive = AxeKernels.dive(BIND, CUE);
    MotionTuning tuning = new MotionTuning(1, Map.of("accel", 0.5D, "terminal", 1D));
    MotionResult first = dive.step(body(new Vec3(0D, 80D, 0D), new Vec3(0.1D, -0.2D, 0D), false, false),
        input(true, false), MotionState.IDLE, tuning);
    assertThat(first.acted()).isTrue();
    assertThat(first.velocity().y()).isCloseTo(-0.7D, within(1.0E-9D));
    assertThat(first.velocity().x()).isEqualTo(0.1D);
    assertThat(first.state().phase()).isEqualTo(AxeKernels.ACTIVE);
    assertThat(first.state().memory().y()).isEqualTo(80D);

    MotionResult capped = dive.step(body(new Vec3(0D, 79D, 0D), new Vec3(0D, -0.9D, 0D), false, false),
        input(true, false), first.state(), tuning);
    assertThat(capped.velocity().y()).isEqualTo(-1D);
  }

  @Test
  void aDiveLandsWithTheBlocksFallen() {
    MotionAbility dive = AxeKernels.dive(BIND, CUE);
    MotionState diving = MotionState.IDLE.enter(AxeKernels.ACTIVE, new Vec3(0D, 90D, 0D));
    MotionResult landed = dive.step(body(new Vec3(0D, 70D, 0D), Vec3.ZERO, true, false), input(false, false), diving,
        MotionTuning.ofLevel(1));
    assertThat(landed.acted()).isTrue();
    assertThat(landed.state().phase()).isZero();
    assertThat(landed.cue().id()).isEqualTo(CUE);
    assertThat(landed.cue().args().number("fallen", 0D)).isEqualTo(20D);
  }

  @Test
  void noDiveWithoutTheBindingOrWhileRising() {
    MotionAbility dive = AxeKernels.dive(BIND, CUE);
    assertThat(dive.step(body(Vec3.ZERO, new Vec3(0D, -1D, 0D), false, false), input(false, false), MotionState.IDLE,
        MotionTuning.ofLevel(1)).acted()).isFalse();
    assertThat(dive.step(body(Vec3.ZERO, new Vec3(0D, 0.4D, 0D), false, false), input(true, false), MotionState.IDLE,
        MotionTuning.ofLevel(1)).acted()).isFalse();
  }

  @Test
  void aPullFliesToTheTargetAndStopsThere() {
    MotionAbility pull = AxeKernels.pull(BIND);
    MotionTuning tuning = new MotionTuning(1, Map.of("active", 1D, "tx", 10D, "ty", 64D, "tz", 0D, "speed", 2D));
    MotionResult start = pull.step(body(new Vec3(0D, 64D, 0D), Vec3.ZERO, true, false), input(false, true),
        MotionState.IDLE, tuning);
    assertThat(start.acted()).isTrue();
    assertThat(start.gravityScale()).isZero();
    assertThat(start.velocity()).isEqualTo(new Vec3(2D, 0D, 0D));

    MotionResult arrived = pull.step(body(new Vec3(9.5D, 64D, 0D), Vec3.ZERO, false, false), input(false, false),
        start.state(), tuning);
    assertThat(arrived.state().phase()).isZero();
    assertThat(arrived.state().cooldownTicks()).isEqualTo(10);
    assertThat(arrived.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void aPullNeedsAnActiveTarget() {
    MotionAbility pull = AxeKernels.pull(BIND);
    assertThat(pull.step(body(Vec3.ZERO, Vec3.ZERO, true, false), input(false, true), MotionState.IDLE,
        MotionTuning.ofLevel(1)).acted()).isFalse();
  }

  @Test
  void aPullThatHoldsKeepsThePlayerInPlaceThenLetsGo() {
    MotionAbility pull = AxeKernels.pull(BIND);
    MotionTuning tuning = new MotionTuning(1, Map.of("active", 1D, "tx", 1D, "ty", 0D, "tz", 0D, "hold", 2D));
    MotionResult arrived = pull.step(body(new Vec3(0.5D, 0D, 0D), Vec3.ZERO, false, false), input(false, true),
        MotionState.IDLE, tuning);
    assertThat(arrived.state().phase()).isEqualTo(AxeKernels.HOLDING);
    MotionResult held = pull.step(body(new Vec3(1D, 0D, 0D), Vec3.ZERO, false, false), input(false, false),
        arrived.state(), tuning);
    assertThat(held.acted()).isTrue();
    assertThat(held.gravityScale()).isZero();
    MotionResult released = pull.step(body(new Vec3(1D, 0D, 0D), Vec3.ZERO, false, false), input(false, false),
        held.state(), tuning);
    assertThat(released.state().phase()).isZero();
  }

  @Test
  void anAnchorPullStartsWithoutAPressAndNeverRepeatsOnTheSameAnchor() {
    MotionAbility pull = AxeKernels.anchorPull();
    MotionTuning tuning = new MotionTuning(1, Map.of("active", 1D, "tx", 10D, "ty", 64D, "tz", 0D, "speed", 2D,
        "cooldown", 1D));
    MotionResult start = pull.step(body(new Vec3(0D, 64D, 0D), Vec3.ZERO, true, false), input(false, false),
        MotionState.IDLE, tuning);
    assertThat(start.acted()).isTrue();
    assertThat(start.velocity()).isEqualTo(new Vec3(2D, 0D, 0D));

    MotionResult arrived = pull.step(body(new Vec3(9.5D, 64D, 0D), Vec3.ZERO, false, false), input(false, false),
        start.state(), tuning);
    assertThat(arrived.state().phase()).isZero();
    MotionState rested = arrived.state().aged().aged();
    assertThat(pull.step(body(new Vec3(9.5D, 64D, 0D), Vec3.ZERO, true, false), input(false, false), rested, tuning)
        .acted()).isFalse();
  }

  @Test
  void anAnchorPullHoldEndsOnItsTimerNotOnAPress() {
    MotionAbility pull = AxeKernels.anchorPull();
    MotionTuning tuning = new MotionTuning(1, Map.of("active", 1D, "tx", 1D, "ty", 0D, "tz", 0D, "hold", 2D));
    MotionResult arrived = pull.step(body(new Vec3(0.5D, 0D, 0D), Vec3.ZERO, false, false), input(false, false),
        MotionState.IDLE, tuning);
    assertThat(arrived.state().phase()).isEqualTo(AxeKernels.HOLDING);
    MotionResult held = pull.step(body(new Vec3(1D, 0D, 0D), Vec3.ZERO, false, false), input(false, true),
        arrived.state(), tuning);
    assertThat(held.state().phase()).isEqualTo(AxeKernels.HOLDING);
  }

  @Test
  void aSprintBurstFiresWhenASprintStartsAndRespectsItsCooldown() {
    MotionAbility burst = AxeKernels.sprintBurst();
    MotionTuning tuning = new MotionTuning(1, Map.of("speed", 1D, "lift", 0.2D, "cooldown", 5D));
    assertThat(burst.step(body(Vec3.ZERO, Vec3.ZERO, true, false), input(false, true), MotionState.IDLE, tuning)
        .acted()).isFalse();
    MotionResult fired = burst.step(body(Vec3.ZERO, Vec3.ZERO, true, true), input(false, true), MotionState.IDLE, tuning);
    assertThat(fired.acted()).isTrue();
    assertThat(fired.velocity().x()).isEqualTo(1D);
    assertThat(fired.velocity().y()).isEqualTo(0.2D);
    assertThat(fired.state().cooldownTicks()).isEqualTo(5);
    assertThat(burst.step(body(Vec3.ZERO, Vec3.ZERO, true, true), input(false, true), fired.state(), tuning)
        .acted()).isFalse();
    MotionState stopped = burst.step(body(Vec3.ZERO, Vec3.ZERO, true, false), input(false, false),
        fired.state().withCooldown(0), tuning).state();
    assertThat(burst.step(body(Vec3.ZERO, Vec3.ZERO, true, true), input(false, false), stopped, tuning).acted())
        .isTrue();
  }

  @Test
  void aCushionCapsTheFallOnlyWhileActive() {
    MotionAbility cushion = AxeKernels.cushion();
    MotionTuning active = new MotionTuning(1, Map.of("active", 1D, "maxFall", 0.5D));
    MotionResult capped = cushion.step(body(Vec3.ZERO, new Vec3(0D, -2D, 0D), false, false), input(false, false),
        MotionState.IDLE, active);
    assertThat(capped.velocity().y()).isEqualTo(-0.5D);
    assertThat(cushion.step(body(Vec3.ZERO, new Vec3(0D, -2D, 0D), false, false), input(false, false),
        MotionState.IDLE, MotionTuning.ofLevel(1)).acted()).isFalse();
  }

  private static MotionBody body(Vec3 position, Vec3 velocity, boolean onGround, boolean sprinting) {
    return new MotionBody() {
      @Override
      public Vec3 position() {
        return position;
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
        return sprinting;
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
        return -1D;
      }
    };
  }

  private static MotionInput input(boolean down, boolean pressed) {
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
      public boolean down(Id binding) {
        return BIND.equals(binding) && (down || pressed);
      }

      @Override
      public boolean pressed(Id binding) {
        return BIND.equals(binding) && pressed;
      }

      @Override
      public boolean released(Id binding) {
        return false;
      }

      @Override
      public float forward() {
        return 0F;
      }

      @Override
      public float strafe() {
        return 0F;
      }

      @Override
      public Vec3 look() {
        return new Vec3(1D, 0D, 0D);
      }

      @Override
      public long tick() {
        return 0L;
      }
    };
  }
}

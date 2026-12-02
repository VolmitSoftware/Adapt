package art.arcane.adapt.content.adaptation.sword;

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

class SwordsKernelsTest {
  private static final Id TRIGGER = Id.adapt("swords/test");
  private static final Id CUE = Id.adapt("swords/test_cue");
  private static final MotionState ARMED = MotionState.IDLE.withCharges(1);

  @Test
  void lungeAddsHorizontalSurgeAndLiftOnSprintingPress() {
    MotionAbility lunge = SwordsKernels.lunge(0.8D, 0.2D, 7, CUE);
    MotionResult result = lunge.step(new Body(true, true, new Vec3(0.1D, 0D, 0D)), new Input(true, new Vec3(0D, -0.6D, 0.8D)),
        ARMED, MotionTuning.ofLevel(1));

    assertThat(result.acted()).isTrue();
    assertThat(result.velocity().x()).isCloseTo(0.1D, within(1.0E-9D));
    assertThat(result.velocity().y()).isCloseTo(0.2D, within(1.0E-9D));
    assertThat(result.velocity().z()).isCloseTo(0.8D, within(1.0E-9D));
    assertThat(result.state().cooldownTicks()).isEqualTo(7);
    assertThat(result.cue().id()).isEqualTo(CUE);
  }

  @Test
  void lungeNeedsTheChargeTheServerArmsForASword() {
    MotionAbility lunge = SwordsKernels.lunge(0.8D, 0.2D, 7, null);

    assertThat(lunge.step(new Body(true, true, Vec3.ZERO), new Input(true, new Vec3(0D, 0D, 1D)), MotionState.IDLE,
        MotionTuning.ofLevel(1)).acted()).isFalse();
  }

  @Test
  void lungeWaitsForSprintPressAndCooldown() {
    MotionAbility lunge = SwordsKernels.lunge(0.8D, 0.2D, 7, null);

    assertThat(lunge.step(new Body(false, true, Vec3.ZERO), new Input(true, new Vec3(0D, 0D, 1D)), MotionState.IDLE,
        MotionTuning.ofLevel(1)).acted()).isFalse();
    assertThat(lunge.step(new Body(true, true, Vec3.ZERO), new Input(false, new Vec3(0D, 0D, 1D)), MotionState.IDLE,
        MotionTuning.ofLevel(1)).acted()).isFalse();
    assertThat(lunge.step(new Body(true, true, Vec3.ZERO), new Input(true, new Vec3(0D, 0D, 1D)),
        ARMED.withCooldown(3), MotionTuning.ofLevel(1)).acted()).isFalse();
  }

  @Test
  void lungeTuningOverridesSpeedAndAirborneRule() {
    MotionAbility lunge = SwordsKernels.lunge(0.8D, 0.2D, 7, null);
    MotionTuning airborne = new MotionTuning(1, Map.of(SwordsKernels.AIRBORNE, 1D, SwordsKernels.SPEED, 0.5D));

    assertThat(lunge.step(new Body(true, true, Vec3.ZERO), new Input(true, new Vec3(1D, 0D, 0D)), MotionState.IDLE,
        airborne).acted()).isFalse();
    MotionResult inAir = lunge.step(new Body(true, false, Vec3.ZERO), new Input(true, new Vec3(1D, 0D, 0D)),
        ARMED, airborne);
    assertThat(inAir.velocity().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void dashHoldsSpeedWithoutGravityThenBrakes() {
    MotionAbility dash = SwordsKernels.dash(TRIGGER, 2D, 2, 20, 0, CUE);
    Body body = new Body(false, true, Vec3.ZERO);
    MotionResult start = dash.step(body, new Input(true, new Vec3(0D, 0D, 1D)), MotionState.IDLE,
        MotionTuning.ofLevel(1));
    assertThat(start.acted()).isTrue();
    assertThat(start.gravityScale()).isZero();
    assertThat(start.velocity().z()).isCloseTo(2D, within(1.0E-9D));

    MotionResult held = dash.step(body, new Input(false, Vec3.ZERO), start.state(), MotionTuning.ofLevel(1));
    assertThat(held.velocity().z()).isCloseTo(2D, within(1.0E-9D));
    MotionResult brake = dash.step(body, new Input(false, Vec3.ZERO), held.state(), MotionTuning.ofLevel(1));
    assertThat(brake.velocity().z()).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(brake.state().phase()).isZero();
  }

  @Test
  void dashWithChargeCostWaitsForAReadiedCharge() {
    MotionAbility dash = SwordsKernels.dash(TRIGGER, 2D, 2, 20, 1, null);
    assertThat(dash.step(new Body(false, true, Vec3.ZERO), new Input(true, new Vec3(0D, 0D, 1D)), MotionState.IDLE,
        MotionTuning.ofLevel(1)).acted()).isFalse();
    MotionResult readied = dash.step(new Body(false, true, Vec3.ZERO), new Input(true, new Vec3(0D, 0D, 1D)),
        MotionState.IDLE.withCharges(1), MotionTuning.ofLevel(1));
    assertThat(readied.acted()).isTrue();
    assertThat(readied.chargeSpend()).isEqualTo(1);
  }

  @Test
  void queuedSpendsOneChargeOnTunedVelocity() {
    MotionAbility queued = SwordsKernels.queued(CUE);
    MotionTuning tuning = new MotionTuning(1, Map.of(SwordsKernels.VX, 0.3D, SwordsKernels.VY, 0.1D, SwordsKernels.VZ, -0.4D));

    assertThat(queued.step(new Body(false, true, Vec3.ZERO), new Input(false, Vec3.ZERO), MotionState.IDLE, tuning)
        .acted()).isFalse();
    MotionResult result = queued.step(new Body(false, true, Vec3.ZERO), new Input(false, Vec3.ZERO),
        MotionState.IDLE.withCharges(1), tuning);
    assertThat(result.acted()).isTrue();
    assertThat(result.chargeSpend()).isEqualTo(1);
    assertThat(result.velocity()).isEqualTo(new Vec3(0.3D, 0.1D, -0.4D));
  }

  @Test
  void queuedHoldsItsVelocityWithoutGravityForTheTunedTicks() {
    MotionAbility queued = SwordsKernels.queued(null);
    MotionTuning tuning = new MotionTuning(1, Map.of(SwordsKernels.VX, 1D, SwordsKernels.TICKS, 2D));
    Body body = new Body(false, true, Vec3.ZERO);

    MotionResult start = queued.step(body, new Input(false, Vec3.ZERO), MotionState.IDLE.withCharges(1), tuning);
    assertThat(start.gravityScale()).isZero();
    MotionResult held = queued.step(body, new Input(false, Vec3.ZERO), start.state().withCharges(0), tuning);
    assertThat(held.acted()).isTrue();
    assertThat(held.velocity()).isEqualTo(new Vec3(1D, 0D, 0D));
    MotionResult done = queued.step(body, new Input(false, Vec3.ZERO), held.state(), tuning);
    assertThat(done.acted()).isFalse();
    assertThat(done.state().phase()).isZero();
  }

  @Test
  void horizontalFacingFallsBackWhenLookingStraightDown() {
    assertThat(SwordsKernels.horizontal(new Vec3(0D, -1D, 0D))).isEqualTo(new Vec3(0D, 0D, 1D));
  }

  private record Body(boolean sprinting, boolean onGround, Vec3 velocity) implements MotionBody {
    @Override
    public Vec3 position() {
      return Vec3.ZERO;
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
  }

  private record Input(boolean press, Vec3 look) implements MotionInput {
    @Override
    public boolean down(VanillaAction action) {
      return press && action == VanillaAction.ATTACK;
    }

    @Override
    public boolean pressed(VanillaAction action) {
      return press && action == VanillaAction.ATTACK;
    }

    @Override
    public boolean released(VanillaAction action) {
      return false;
    }

    @Override
    public boolean down(Id binding) {
      return press && TRIGGER.equals(binding);
    }

    @Override
    public boolean pressed(Id binding) {
      return press && TRIGGER.equals(binding);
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
    public long tick() {
      return 0L;
    }
  }
}

package art.arcane.adapt.content.adaptation.enchanting;

import art.arcane.adapt.api.input.VanillaAction;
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

class GrindstoneDashTest {
  private static final MotionState BANKED = MotionState.IDLE.withCharges(2);

  @Test
  void aSneakingSwingInTheAirDashesAlongTheFlatLookAndSpendsACharge() {
    MotionResult result = GrindstoneDash.step(new Body(false), new Input(true, true, new Vec3(0D, 0.8D, 1D)), BANKED,
        MotionTuning.ofLevel(1));

    assertThat(result.acted()).isTrue();
    assertThat(result.velocity()).isEqualTo(new Vec3(0D, GrindstoneDash.LIFT, GrindstoneDash.SPEED));
    assertThat(result.chargeSpend()).isEqualTo(1);
    assertThat(result.state().cooldownTicks()).isEqualTo(GrindstoneDash.COOLDOWN_TICKS);
    assertThat(result.cue()).isNotNull();
  }

  @Test
  void theTuningSetsSpeedAndLift() {
    MotionResult result = GrindstoneDash.step(new Body(false), new Input(true, true, new Vec3(1D, 0D, 0D)), BANKED,
        new MotionTuning(2, Map.of("speed", 2D, "lift", 0.5D)));

    assertThat(result.velocity()).isEqualTo(new Vec3(2D, 0.5D, 0D));
  }

  @Test
  void nothingHappensOnTheGroundWithoutSneakWithoutChargesOrWithoutAPress() {
    Vec3 look = new Vec3(1D, 0D, 0D);

    assertThat(GrindstoneDash.step(new Body(true), new Input(true, true, look), BANKED, MotionTuning.ofLevel(1)).acted())
        .isFalse();
    assertThat(GrindstoneDash.step(new Body(false), new Input(true, false, look), BANKED, MotionTuning.ofLevel(1))
        .acted()).isFalse();
    assertThat(GrindstoneDash.step(new Body(false), new Input(true, true, look), MotionState.IDLE,
        MotionTuning.ofLevel(1)).acted()).isFalse();
    assertThat(GrindstoneDash.step(new Body(false), new Input(false, true, look), BANKED, MotionTuning.ofLevel(1))
        .acted()).isFalse();
  }

  @Test
  void lookingStraightUpOrDownDoesNotDash() {
    assertThat(GrindstoneDash.step(new Body(false), new Input(true, true, new Vec3(0D, 1D, 0D)), BANKED,
        MotionTuning.ofLevel(1)).acted()).isFalse();
  }

  @Test
  void aDashCoolsDownBeforeTheNext() {
    MotionResult result = GrindstoneDash.step(new Body(false), new Input(true, true, new Vec3(1D, 0D, 0D)),
        BANKED.withCooldown(3), MotionTuning.ofLevel(1));

    assertThat(result.acted()).isFalse();
    assertThat(result.state().cooldownTicks()).isEqualTo(2);
  }

  @Test
  void onAKeyOfItsOwnThePressAloneDashes() {
    Input ownKey = new Input(true, false, new Vec3(1D, 0D, 0D), false);

    assertThat(GrindstoneDash.step(new Body(false), ownKey, BANKED, MotionTuning.ofLevel(1)).acted()).isTrue();
  }

  private record Input(boolean swing, boolean sneaking, Vec3 look, boolean followsAttack) implements MotionInput {
    Input(boolean swing, boolean sneaking, Vec3 look) {
      this(swing, sneaking, look, true);
    }

    @Override
    public boolean following(Id binding) {
      return followsAttack;
    }

    @Override
    public boolean down(VanillaAction action) {
      return action == VanillaAction.SNEAK && sneaking;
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
      return swing && binding.equals(GrindstoneDash.BINDING);
    }

    @Override
    public boolean pressed(Id binding) {
      return swing && binding.equals(GrindstoneDash.BINDING);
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
      return -1D;
    }
  }
}

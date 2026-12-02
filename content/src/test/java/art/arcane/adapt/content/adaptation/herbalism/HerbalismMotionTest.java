package art.arcane.adapt.content.adaptation.herbalism;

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

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class HerbalismMotionTest {
  @Test
  void driftHoldsAFixedSinkRateOnlyWhileChargedFallingAndHeld() {
    Body body = new Body(Vec3.ZERO, false, false);
    body.velocity = new Vec3(0.1D, -0.6D, 0D);
    MotionTuning tuning = new MotionTuning(1, Map.of("rate", 0.08D));
    Input held = Input.holding(HerbalismMotion.DRIFT_BINDING);
    assertThat(HerbalismMotion.DRIFT.step(body, held, MotionState.IDLE, tuning).acted()).isFalse();
    assertThat(HerbalismMotion.DRIFT.step(body, Input.none(), MotionState.IDLE.withCharges(1), tuning).acted())
        .isFalse();
    MotionResult drift = HerbalismMotion.DRIFT.step(body, held, MotionState.IDLE.withCharges(1), tuning);
    assertThat(drift.velocity()).isEqualTo(new Vec3(0.1D, -0.08D, 0D));
    assertThat(drift.gravityScale()).isZero();
    body.onGround = true;
    assertThat(HerbalismMotion.DRIFT.step(body, held, MotionState.IDLE.withCharges(1), tuning).acted()).isFalse();
  }

  @Test
  void sidestepGoesToTheStrafedSide() {
    Body body = new Body(Vec3.ZERO, true, false);
    MotionTuning tuning = new MotionTuning(1, Map.of("speed", 1D));
    MotionResult right = HerbalismMotion.SIDESTEP.step(body, Input.strafing(0F), MotionState.IDLE.withCharges(1), tuning);
    MotionResult left = HerbalismMotion.SIDESTEP.step(body, Input.strafing(1F), MotionState.IDLE.withCharges(1), tuning);
    assertThat(right.chargeSpend()).isEqualTo(1);
    assertThat(right.velocity().x()).isEqualTo(-1D);
    assertThat(left.velocity().x()).isEqualTo(1D);
    assertThat(right.velocity().y()).isEqualTo(0.15D);
    assertThat(HerbalismMotion.SIDESTEP.step(body, Input.none(), MotionState.IDLE, tuning).acted()).isFalse();
  }

  @Test
  void footholdsSlideAtVineSpeedAgainstAWall() {
    Body body = new Body(Vec3.ZERO, false, false);
    body.velocity = new Vec3(0D, -0.9D, 0D);
    MotionTuning tuning = new MotionTuning(1, Map.of("slide", 0.15D));
    assertThat(HerbalismMotion.FOOTHOLDS.step(body, Input.none(), MotionState.IDLE.withCharges(2), tuning).acted())
        .isFalse();
    body.wall = Optional.of(new WallContact(new Vec3(1D, 0D, 0D), 0.1D));
    MotionResult slide = HerbalismMotion.FOOTHOLDS.step(body, Input.none(), MotionState.IDLE.withCharges(2), tuning);
    assertThat(slide.velocity().y()).isEqualTo(-0.15D);
  }

  @Test
  void sweepOrderRunsOutwardFromTheCentre() {
    List<int[]> ordered = HerbalismMotion.sweepOrder(List.of(new int[]{2, 0}, new int[]{0, 0}, new int[]{1, 1},
        new int[]{0, 1}));
    assertThat(ordered.get(0)).containsExactly(0, 0);
    assertThat(ordered.get(1)).containsExactly(0, 1);
    assertThat(ordered.get(2)).containsExactly(1, 1);
    assertThat(ordered.get(3)).containsExactly(2, 0);
  }

  static final class Body implements MotionBody {
    Vec3 position;
    Vec3 velocity = Vec3.ZERO;
    Optional<WallContact> wall = Optional.empty();
    boolean onGround;
    boolean blocked;
    boolean sprinting;

    Body(Vec3 position, boolean onGround, boolean blocked) {
      this.position = position;
      this.onGround = onGround;
      this.blocked = blocked;
    }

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
      return wall;
    }

    @Override
    public Id blockAt(double dx, double dy, double dz) {
      return Id.minecraft("dirt");
    }

    @Override
    public boolean collides(double dx, double dy, double dz) {
      return blocked;
    }

    @Override
    public double ledgeBelow(double maxDrop) {
      return 0D;
    }
  }

  static final class Input implements MotionInput {
    private final Set<VanillaAction> pressed;
    private final Set<Id> held;
    private final Vec3 look;
    private final float strafe;

    private Input(Set<Id> held, Vec3 look, float strafe) {
      this.pressed = Set.of();
      this.held = held;
      this.look = look;
      this.strafe = strafe;
    }

    static Input none() {
      return new Input(Set.of(), new Vec3(0D, 0D, 1D), 0F);
    }

    static Input holding(Id binding) {
      return new Input(Set.of(binding), new Vec3(0D, 0D, 1D), 0F);
    }

    static Input strafing(float strafe) {
      return new Input(Set.of(), new Vec3(0D, 0D, 1D), strafe);
    }

    @Override
    public boolean down(VanillaAction action) {
      return pressed.contains(action);
    }

    @Override
    public boolean pressed(VanillaAction action) {
      return pressed.contains(action);
    }

    @Override
    public boolean released(VanillaAction action) {
      return false;
    }

    @Override
    public boolean down(Id binding) {
      return held.contains(binding);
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
      return 0F;
    }

    @Override
    public float strafe() {
      return strafe;
    }

    @Override
    public Vec3 look() {
      return look;
    }

    @Override
    public long tick() {
      return 0L;
    }
  }
}

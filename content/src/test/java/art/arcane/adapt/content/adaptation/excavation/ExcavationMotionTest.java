package art.arcane.adapt.content.adaptation.excavation;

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

class ExcavationMotionTest {
  @Test
  void burrowWaitsForChargeThenRidesDownToDepth() {
    Body body = new Body(new Vec3(0D, 64D, 0D), true, false);
    MotionTuning tuning = new MotionTuning(1, Map.of("depth", 3D, "speed", 0.5D));
    MotionResult idle = ExcavationMotion.BURROW.step(body, Input.none(), MotionState.IDLE, tuning);
    assertThat(idle.acted()).isFalse();

    MotionResult start = ExcavationMotion.BURROW.step(body, Input.none(), MotionState.IDLE.withCharges(1), tuning);
    assertThat(start.acted()).isTrue();
    assertThat(start.chargeSpend()).isEqualTo(1);
    assertThat(start.velocity()).isEqualTo(new Vec3(0D, -0.5D, 0D));
    assertThat(start.gravityScale()).isZero();
    assertThat(start.state().memory().y()).isEqualTo(61D);

    body.position = new Vec3(0D, 61D, 0D);
    MotionResult arrived = ExcavationMotion.BURROW.step(body, Input.none(), start.state(), tuning);
    assertThat(arrived.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(arrived.state().phase()).isZero();
  }

  @Test
  void burrowEndsWithinOneGravityTickOfTheFloor() {
    Body body = new Body(new Vec3(0D, 64D, 0D), true, false);
    MotionTuning tuning = new MotionTuning(1, Map.of("depth", 1D, "speed", 0.5D));
    MotionResult start = ExcavationMotion.BURROW.step(body, Input.none(), MotionState.IDLE.withCharges(1), tuning);
    body.position = new Vec3(0D, 63.08D, 0D);
    MotionResult end = ExcavationMotion.BURROW.step(body, Input.none(), start.state(), tuning);
    assertThat(end.state().phase()).isZero();
    assertThat(end.gravityScale()).isEqualTo(1D);
    assertThat(ExcavationMotion.arrived(63.2D, 63D, -1D)).isFalse();
    assertThat(ExcavationMotion.arrived(66.95D, 67D, 1D)).isFalse();
  }

  @Test
  void burrowHoldsWhileTheFloorIsNotDugYet() {
    Body body = new Body(new Vec3(0D, 64D, 0D), true, true);
    MotionTuning tuning = new MotionTuning(1, Map.of("depth", 3D));
    MotionResult start = ExcavationMotion.BURROW.step(body, Input.none(), MotionState.IDLE.withCharges(1), tuning);
    assertThat(start.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(start.state().phase()).isEqualTo(1);
  }

  @Test
  void springNeedsAChargeTheGroundAndAJump() {
    Body body = new Body(Vec3.ZERO, true, false);
    MotionTuning tuning = new MotionTuning(1, Map.of("height", 4D));
    assertThat(ExcavationMotion.SPRING.step(body, Input.jump(), MotionState.IDLE, tuning).acted()).isFalse();
    MotionResult sprung = ExcavationMotion.SPRING.step(body, Input.jump(), MotionState.IDLE.withCharges(1), tuning);
    assertThat(sprung.acted()).isTrue();
    assertThat(sprung.velocity().y()).isEqualTo(ExcavationMotion.launchSpeed(4D));
    body.onGround = false;
    assertThat(ExcavationMotion.SPRING.step(body, Input.jump(), MotionState.IDLE.withCharges(1), tuning).acted())
        .isFalse();
  }

  @Test
  void launchSpeedCarriesTheBodyAtLeastTheHeight() {
    double v = ExcavationMotion.launchSpeed(3D);
    assertThat((v * v) / (2D * ExcavationMotion.GRAVITY)).isGreaterThanOrEqualTo(3D);
    assertThat(ExcavationMotion.launchSpeed(-2D)).isEqualTo(0.05D);
  }

  @Test
  void strideBoostsAlongTheFlatLookOnlyWhileSprinting() {
    Body body = new Body(Vec3.ZERO, true, false);
    MotionTuning tuning = new MotionTuning(1, Map.of("speed", 0.5D));
    Input look = Input.looking(new Vec3(0D, -1D, 2D));
    assertThat(ExcavationMotion.STRIDE.step(body, look, MotionState.IDLE.withCharges(1), tuning).acted()).isFalse();
    body.sprinting = true;
    MotionResult burst = ExcavationMotion.STRIDE.step(body, look, MotionState.IDLE.withCharges(1), tuning);
    assertThat(burst.velocity().x()).isZero();
    assertThat(burst.velocity().z()).isEqualTo(0.5D);
  }

  @Test
  void diveStopsDeadOnLanding() {
    Body body = new Body(Vec3.ZERO, false, false);
    MotionTuning tuning = MotionTuning.ofLevel(1);
    assertThat(ExcavationMotion.DIVE.step(body, Input.none(), MotionState.IDLE.withCharges(1), tuning).acted())
        .isFalse();
    body.onGround = true;
    MotionResult landed = ExcavationMotion.DIVE.step(body, Input.none(), MotionState.IDLE.withCharges(1), tuning);
    assertThat(landed.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void ringOrderPutsEdgesBeforeCornersAndKeepsTies() {
    List<int[]> ordered = ExcavationMotion.ringOrder(List.of(new int[]{1, 1, 0}, new int[]{0, 1, 0},
        new int[]{-1, -1, 0}, new int[]{1, 0, 0}));
    assertThat(ordered.get(0)).containsExactly(0, 1, 0);
    assertThat(ordered.get(1)).containsExactly(1, 0, 0);
    assertThat(ordered.get(2)).containsExactly(1, 1, 0);
    assertThat(ordered.get(3)).containsExactly(-1, -1, 0);
  }

  @Test
  void shellDelayScalesWithDistanceAndCaps() {
    assertThat(ExcavationMotion.shellDelay(8D, 0.8D)).isEqualTo(10);
    assertThat(ExcavationMotion.shellDelay(0D, 0.8D)).isZero();
    assertThat(ExcavationMotion.shellDelay(5D, 0D)).isZero();
    assertThat(ExcavationMotion.shellDelay(10_000D, 0.8D)).isEqualTo(100);
  }

  static final class Body implements MotionBody {
    Vec3 position;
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
      return Vec3.ZERO;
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
    private final Vec3 look;

    private Input(Set<VanillaAction> pressed, Vec3 look) {
      this.pressed = pressed;
      this.look = look;
    }

    static Input none() {
      return new Input(Set.of(), new Vec3(0D, 0D, 1D));
    }

    static Input jump() {
      return new Input(Set.of(VanillaAction.JUMP), new Vec3(0D, 0D, 1D));
    }

    static Input looking(Vec3 look) {
      return new Input(Set.of(), look);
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
      return 0F;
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
  }
}

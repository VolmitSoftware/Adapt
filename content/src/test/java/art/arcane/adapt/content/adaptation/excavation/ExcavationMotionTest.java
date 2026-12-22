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
import static org.assertj.core.api.Assertions.within;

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

  @Test
  void climbRisesBySoftOrHardFaceOnlyWhileJumpIsHeld() {
    Wall body = new Wall(Id.minecraft("dirt"), Id.minecraft("dirt"));
    MotionTuning tuning = new MotionTuning(1, Map.of("softSpeed", 4D, "hardSpeed", 2D));
    assertThat(ExcavationMotion.CLIMB.step(body, Keys.of(), MotionState.IDLE, tuning).acted()).isFalse();
    MotionResult soft = ExcavationMotion.CLIMB.step(body, Keys.of(VanillaAction.JUMP), MotionState.IDLE, tuning);
    assertThat(soft.velocity().y()).isEqualTo(0.2D);
    assertThat(soft.gravityScale()).isZero();
    body.eye = Id.minecraft("stone");
    MotionResult hard = ExcavationMotion.CLIMB.step(body, Keys.of(VanillaAction.JUMP), MotionState.IDLE, tuning);
    assertThat(hard.velocity().y()).isEqualTo(0.1D);
    body.wall = false;
    assertThat(ExcavationMotion.CLIMB.step(body, Keys.of(VanillaAction.JUMP), MotionState.IDLE, tuning).acted())
        .isFalse();
  }

  @Test
  void climbIgnoresFacesThatAreNotGroundOrRock() {
    Wall body = new Wall(Id.minecraft("oak_planks"), Id.minecraft("oak_planks"));
    MotionTuning tuning = MotionTuning.ofLevel(1);
    assertThat(ExcavationMotion.CLIMB.step(body, Keys.of(VanillaAction.JUMP), MotionState.IDLE, tuning).acted())
        .isFalse();
  }

  @Test
  void climbClingsWhenSneakingAndMantlesAtTheTopEdge() {
    Wall body = new Wall(Id.minecraft("sand"), Id.minecraft("sand"));
    assertThat(ExcavationMotion.CLIMB.step(body, Keys.of(VanillaAction.SNEAK), MotionState.IDLE,
        MotionTuning.ofLevel(1)).acted()).isFalse();
    MotionTuning full = new MotionTuning(3, Map.of("cling", 1D, "mantle", 1D));
    MotionResult cling = ExcavationMotion.CLIMB.step(body, Keys.of(VanillaAction.SNEAK), MotionState.IDLE, full);
    assertThat(cling.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(cling.gravityScale()).isZero();
    body.eye = Id.minecraft("air");
    assertThat(ExcavationMotion.CLIMB.step(body, Keys.of(VanillaAction.JUMP), MotionState.IDLE,
        MotionTuning.ofLevel(1)).acted()).isFalse();
    MotionResult mantle = ExcavationMotion.CLIMB.step(body, Keys.of(VanillaAction.JUMP), MotionState.IDLE, full);
    assertThat(mantle.velocity().y()).isEqualTo(ExcavationMotion.launchSpeed(1.1D));
    assertThat(mantle.velocity().z()).isEqualTo(0.25D);
  }

  @Test
  void ploughPassesSoftCellsAheadOfASprintButNotPlanks() {
    Wall body = new Wall(Id.minecraft("dirt"), Id.minecraft("gravel"));
    body.sprinting = true;
    body.blocked = true;
    Keys run = Keys.of();
    run.forward = 1F;
    MotionTuning tuning = new MotionTuning(1, Map.of("speed", 0.3D));
    MotionResult cut = ExcavationMotion.PLOUGH.step(body, run, MotionState.IDLE, tuning);
    assertThat(cut.acted()).isTrue();
    assertThat(cut.noCollideTicks()).isEqualTo(1);
    assertThat(cut.velocity().z()).isEqualTo(0.3D);
    body.eye = Id.minecraft("stone");
    assertThat(ExcavationMotion.PLOUGH.step(body, run, MotionState.IDLE, tuning).acted()).isFalse();
    MotionTuning rock = new MotionTuning(2, Map.of("rock", 1D));
    assertThat(ExcavationMotion.PLOUGH.step(body, run, MotionState.IDLE, rock).acted()).isTrue();
    body.eye = Id.minecraft("oak_planks");
    assertThat(ExcavationMotion.PLOUGH.step(body, run, MotionState.IDLE, rock).acted()).isFalse();
    body.eye = Id.minecraft("dirt");
    body.blocked = false;
    assertThat(ExcavationMotion.PLOUGH.step(body, run, MotionState.IDLE, tuning).acted()).isFalse();
    body.blocked = true;
    body.sprinting = false;
    assertThat(ExcavationMotion.PLOUGH.step(body, run, MotionState.IDLE, tuning).acted()).isFalse();
  }

  @Test
  void slideCarrySpendsAChargeThenCarriesForItsLength() {
    Wall body = new Wall(Id.minecraft("air"), Id.minecraft("air"));
    body.wall = false;
    MotionTuning tuning = new MotionTuning(1, Map.of("length", 1D, "speed", 0.5D));
    Keys look = Keys.of();
    assertThat(ExcavationMotion.SLIDE_CARRY.step(body, look, MotionState.IDLE, tuning).acted()).isFalse();
    MotionResult start = ExcavationMotion.SLIDE_CARRY.step(body, look, MotionState.IDLE.withCharges(1), tuning);
    assertThat(start.chargeSpend()).isEqualTo(1);
    assertThat(start.velocity().z()).isEqualTo(0.5D);
    body.velocity = new Vec3(0D, 0D, 0.9D);
    look.look = new Vec3(1D, 0D, 0D);
    MotionResult carried = ExcavationMotion.SLIDE_CARRY.step(body, look, start.state(), tuning);
    assertThat(carried.chargeSpend()).isZero();
    assertThat(carried.velocity().z()).isEqualTo(0.9D);
    assertThat(carried.velocity().x()).isZero();
    MotionResult done = ExcavationMotion.SLIDE_CARRY.step(body, look, carried.state(), tuning);
    assertThat(done.acted()).isFalse();
    assertThat(done.state().phase()).isZero();
  }

  @Test
  void slideCarryStopsAtWallsLiquidsAndDrops() {
    Wall body = new Wall(Id.minecraft("air"), Id.minecraft("air"));
    MotionTuning tuning = new MotionTuning(1, Map.of("length", 20D));
    MotionResult start = ExcavationMotion.SLIDE_CARRY.step(body, Keys.of(), MotionState.IDLE.withCharges(1), tuning);
    body.blocked = true;
    assertThat(ExcavationMotion.SLIDE_CARRY.step(body, Keys.of(), start.state(), tuning).state().phase()).isZero();
    body.blocked = false;
    body.fluid = MotionBody.Fluid.WATER;
    assertThat(ExcavationMotion.SLIDE_CARRY.step(body, Keys.of(), start.state(), tuning).acted()).isFalse();
    body.fluid = MotionBody.Fluid.NONE;
    body.onGround = false;
    body.ledge = -1D;
    assertThat(ExcavationMotion.SLIDE_CARRY.step(body, Keys.of(), start.state(), tuning).acted()).isFalse();
    body.ledge = 2D;
    assertThat(ExcavationMotion.SLIDE_CARRY.step(body, Keys.of(), start.state(), tuning).acted()).isTrue();
  }

  @Test
  void moleRunsAtSneakSpeedAlongAClampedLookUntilSneakIsReleased() {
    Wall body = new Wall(Id.minecraft("dirt"), Id.minecraft("dirt"));
    MotionTuning tuning = new MotionTuning(1, Map.of("speed", 2D));
    Keys sneak = Keys.of(VanillaAction.SNEAK);
    sneak.look = new Vec3(0D, -5D, 1D);
    assertThat(ExcavationMotion.MOLE.step(body, sneak, MotionState.IDLE, tuning).acted()).isFalse();
    assertThat(ExcavationMotion.MOLE.step(body, Keys.of(), MotionState.IDLE.withCharges(1), tuning).acted())
        .isFalse();
    MotionResult start = ExcavationMotion.MOLE.step(body, sneak, MotionState.IDLE.withCharges(1), tuning);
    assertThat(start.chargeSpend()).isEqualTo(1);
    assertThat(start.gravityScale()).isZero();
    assertThat(start.velocity().z()).isCloseTo(0.1D * Math.cos(Math.toRadians(45D)), within(1.0E-9D));
    assertThat(start.velocity().y()).isCloseTo(-0.1D * Math.sin(Math.toRadians(45D)), within(1.0E-9D));
    body.blocked = true;
    MotionResult held = ExcavationMotion.MOLE.step(body, sneak, start.state(), tuning);
    assertThat(held.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(held.gravityScale()).isZero();
    assertThat(held.state().phase()).isEqualTo(1);
    MotionResult surfaced = ExcavationMotion.MOLE.step(body, Keys.of(), held.state(), tuning);
    assertThat(surfaced.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(surfaced.state().phase()).isZero();
  }

  @Test
  void passageRidesTheTunedHeadingForItsLengthAndStopsAtAClosedCell() {
    Wall body = new Wall(Id.minecraft("air"), Id.minecraft("air"));
    MotionTuning tuning = new MotionTuning(1, Map.of("speed", 10D, "length", 1D, "dx", 2D, "dy", 0D, "dz", 0D));
    assertThat(ExcavationMotion.PASSAGE.step(body, Keys.of(), MotionState.IDLE, tuning).acted()).isFalse();
    MotionResult start = ExcavationMotion.PASSAGE.step(body, Keys.of(), MotionState.IDLE.withCharges(1), tuning);
    assertThat(start.chargeSpend()).isEqualTo(1);
    assertThat(start.velocity()).isEqualTo(new Vec3(0.5D, 0D, 0D));
    assertThat(start.gravityScale()).isZero();
    MotionResult second = ExcavationMotion.PASSAGE.step(body, Keys.of(), start.state(), tuning);
    assertThat(second.velocity().x()).isEqualTo(0.5D);
    MotionResult done = ExcavationMotion.PASSAGE.step(body, Keys.of(), second.state(), tuning);
    assertThat(done.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(done.state().phase()).isZero();
    MotionResult again = ExcavationMotion.PASSAGE.step(body, Keys.of(), MotionState.IDLE.withCharges(1), tuning);
    body.blocked = true;
    MotionResult wall = ExcavationMotion.PASSAGE.step(body, Keys.of(), again.state(), tuning);
    assertThat(wall.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(wall.state().phase()).isZero();
  }

  @Test
  void passageWithoutATunedHeadingRisesAtMostThirtyDegreesAndNeverDips() {
    MotionTuning tuning = MotionTuning.ofLevel(1);
    Vec3 up = ExcavationMotion.passageHeading(new Vec3(0D, 3D, 1D), tuning);
    assertThat(up.y()).isCloseTo(Math.sin(Math.toRadians(30D)), within(1.0E-9D));
    Vec3 down = ExcavationMotion.passageHeading(new Vec3(1D, -1D, 0D), tuning);
    assertThat(down.y()).isZero();
    assertThat(down.x()).isCloseTo(1D, within(1.0E-9D));
    assertThat(ExcavationMotion.passageHeading(new Vec3(0D, -1D, 0D), tuning)).isEqualTo(Vec3.ZERO);
  }

  /** A body facing a wall along +Z whose feet and eye cells are set by the test. */
  static final class Wall implements MotionBody {
    Id feet;
    Id eye;
    boolean wall = true;
    boolean blocked;
    boolean sprinting;
    boolean onGround = true;
    double ledge;
    Vec3 velocity = Vec3.ZERO;
    Fluid fluid = Fluid.NONE;

    Wall(Id feet, Id eye) {
      this.feet = feet;
      this.eye = eye;
    }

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
      return sprinting;
    }

    @Override
    public Fluid fluid() {
      return fluid;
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
      return wall ? Optional.of(new WallContact(new Vec3(0D, 0D, -1D), 0D)) : Optional.empty();
    }

    @Override
    public Id blockAt(double dx, double dy, double dz) {
      return dy < 1D ? feet : eye;
    }

    @Override
    public boolean collides(double dx, double dy, double dz) {
      return blocked;
    }

    @Override
    public double ledgeBelow(double maxDrop) {
      return ledge;
    }
  }

  static final class Keys implements MotionInput {
    final Set<VanillaAction> held;
    float forward;
    Vec3 look = new Vec3(0D, 0D, 1D);

    private Keys(Set<VanillaAction> held) {
      this.held = held;
    }

    static Keys of(VanillaAction... actions) {
      return new Keys(Set.of(actions));
    }

    @Override
    public boolean down(VanillaAction action) {
      return held.contains(action);
    }

    @Override
    public boolean pressed(VanillaAction action) {
      return held.contains(action);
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
      return forward;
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

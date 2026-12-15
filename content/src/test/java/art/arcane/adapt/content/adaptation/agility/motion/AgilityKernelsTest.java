package art.arcane.adapt.content.adaptation.agility.motion;

import java.util.Map;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.motion.WallContact;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class AgilityKernelsTest {
  private static final MotionTuning TUNING = MotionTuning.ofLevel(3);
  private static final Id WALL = AgilityMotionIds.BIND_WALL_JUMP;

  private static MotionState charged(int charges) {
    return MotionState.IDLE.withCharges(charges);
  }

  @Test
  void wallJumpLatchesOnlyOnRealContact() {
    MotionAbility kernel = AgilityKernels.wallJump(WALL);
    KernelFakes.Body body = new KernelFakes.Body();
    body.onGround = false;
    body.velocity = new Vec3(0.0D, -0.4D, 0.0D);
    KernelFakes.Input input = new KernelFakes.Input().hold(WALL);

    MotionResult free = kernel.step(body, input, charged(2), TUNING);
    assertThat(free.acted()).isFalse();
    assertThat(free.state().phase()).isEqualTo(AgilityKernels.IDLE);

    body.wall = new WallContact(new Vec3(-1.0D, 0.0D, 0.0D), 0.1D);
    MotionResult latched = kernel.step(body, input, charged(2), TUNING);
    assertThat(latched.acted()).isTrue();
    assertThat(latched.state().phase()).isEqualTo(AgilityKernels.LATCHED);
    assertThat(latched.velocity().y()).isGreaterThanOrEqualTo(-0.05D);
    assertThat(latched.cue().id()).isEqualTo(AgilityMotionIds.CUE_WALL_LATCH);
  }

  @Test
  void wallJumpSlidesWithFrictionInsteadOfHanging() {
    MotionAbility kernel = AgilityKernels.wallJump(WALL);
    KernelFakes.Body body = new KernelFakes.Body();
    body.onGround = false;
    body.wall = new WallContact(new Vec3(-1.0D, 0.0D, 0.0D), 0.1D);
    body.velocity = new Vec3(0.0D, -0.6D, 0.0D);
    MotionState latched = charged(2).enter(AgilityKernels.LATCHED, body.wall.normal());

    MotionResult result = kernel.step(body, new KernelFakes.Input().hold(WALL), latched, TUNING);

    assertThat(result.velocity().y()).isLessThan(0.0D).isGreaterThanOrEqualTo(-0.03D);
  }

  /** The modded body adds back the gravity a result scales away before the move, so that lift counts as rise. */
  private static double tickRise(MotionResult result) {
    return result.velocity().y() + 0.08D * (1.0D - result.gravityScale());
  }

  @Test
  void wallJumpNeverRisesWhileLatched() {
    MotionAbility kernel = AgilityKernels.wallJump(WALL);
    Vec3 normal = new Vec3(-1.0D, 0.0D, 0.0D);
    for (double vy : new double[] {0.4D, 0.0D, -0.04D, -0.6D}) {
      for (double run : new double[] {0.0D, 0.3D}) {
        KernelFakes.Body body = new KernelFakes.Body();
        body.onGround = false;
        body.wall = new WallContact(normal, 0.1D);
        body.velocity = new Vec3(0.0D, vy, run);
        MotionResult entry = kernel.step(body, new KernelFakes.Input().hold(WALL), charged(2), TUNING);
        assertThat(entry.state().phase()).isEqualTo(AgilityKernels.LATCHED);
        assertThat(tickRise(entry)).as("latch at vy %s run %s", vy, run).isLessThanOrEqualTo(0.0D);
        MotionResult held = kernel.step(body, new KernelFakes.Input().hold(WALL),
            charged(2).enter(AgilityKernels.LATCHED, normal), TUNING);
        assertThat(held.state().phase()).isEqualTo(AgilityKernels.LATCHED);
        assertThat(tickRise(held)).as("cling at vy %s run %s", vy, run).isLessThanOrEqualTo(0.0D);
      }
    }
  }

  @Test
  void aLatchFromAStandingJumpStillHangsWhenSneakIsReleasedHalfASecondLater() {
    MotionAbility kernel = AgilityKernels.wallJump(WALL);
    KernelFakes.Body body = new KernelFakes.Body();
    body.onGround = false;
    body.wall = new WallContact(new Vec3(-1.0D, 0.0D, 0.0D), 0.1D);
    MotionState state = charged(2).enter(AgilityKernels.LATCHED, body.wall.normal());
    double height = 1.0D;
    for (int tick = 0; tick < 10; tick++) {
      MotionResult held = kernel.step(body, new KernelFakes.Input().hold(WALL), state, TUNING);
      state = held.state();
      body.velocity = held.velocity();
      height += held.velocity().y();
    }

    assertThat(height).isGreaterThan(0.5D);
    assertThat(state.phase()).isEqualTo(AgilityKernels.LATCHED);
  }

  @Test
  void wallJumpRunsAlongTheWallAtSpeed() {
    MotionAbility kernel = AgilityKernels.wallJump(WALL);
    KernelFakes.Body body = new KernelFakes.Body();
    body.onGround = false;
    body.wall = new WallContact(new Vec3(-1.0D, 0.0D, 0.0D), 0.1D);
    body.velocity = new Vec3(0.0D, -0.1D, 0.3D);
    MotionState latched = charged(2).enter(AgilityKernels.LATCHED, body.wall.normal());

    MotionResult result = kernel.step(body, new KernelFakes.Input().hold(WALL), latched, TUNING);

    assertThat(result.velocity().y()).isCloseTo(-0.02D, within(1.0E-9D));
    assertThat(result.velocity().z()).isCloseTo(0.3D, within(1.0E-9D));
  }

  @Test
  void wallJumpKicksAlongTheNormalOnRelease() {
    MotionAbility kernel = AgilityKernels.wallJump(WALL);
    KernelFakes.Body body = new KernelFakes.Body();
    body.onGround = false;
    body.wall = new WallContact(new Vec3(-1.0D, 0.0D, 0.0D), 0.1D);
    MotionState latched = charged(2).enter(AgilityKernels.LATCHED, body.wall.normal());
    KernelFakes.Input input = new KernelFakes.Input().release(WALL);
    input.look = new Vec3(1.0D, 0.0D, 0.0D);

    MotionResult result = kernel.step(body, input, latched, TUNING);

    assertThat(result.acted()).isTrue();
    assertThat(result.chargeSpend()).isEqualTo(1);
    assertThat(result.velocity().x()).isLessThan(0.0D);
    assertThat(result.velocity().y()).isCloseTo(0.625D, within(1.0E-9D));
    assertThat(result.state().phase()).isEqualTo(AgilityKernels.IDLE);
    assertThat(result.cue().id()).isEqualTo(AgilityMotionIds.CUE_WALL_KICK);
  }

  @Test
  void wallJumpDropsWithoutKickWhenTheReleaseEdgeIsWithheld() {
    MotionAbility kernel = AgilityKernels.wallJump(WALL);
    KernelFakes.Body body = new KernelFakes.Body();
    body.onGround = false;
    body.wall = new WallContact(new Vec3(-1.0D, 0.0D, 0.0D), 0.1D);
    MotionState latched = charged(2).enter(AgilityKernels.LATCHED, body.wall.normal());

    MotionResult result = kernel.step(body, new KernelFakes.Input(), latched, TUNING);

    assertThat(result.acted()).isFalse();
    assertThat(result.state().phase()).isEqualTo(AgilityKernels.IDLE);
  }

  @Test
  void wallJumpNeedsACharge() {
    MotionAbility kernel = AgilityKernels.wallJump(WALL);
    KernelFakes.Body body = new KernelFakes.Body();
    body.onGround = false;
    body.wall = new WallContact(new Vec3(-1.0D, 0.0D, 0.0D), 0.1D);

    MotionResult result = kernel.step(body, new KernelFakes.Input().hold(WALL), charged(0), TUNING);

    assertThat(result.acted()).isFalse();
  }

  @Test
  void airDashNeedsASprintJump() {
    Id dash = AgilityMotionIds.BIND_AIR_DASH;
    MotionAbility kernel = AgilityKernels.airDash(dash);
    KernelFakes.Body body = new KernelFakes.Body();
    body.sprinting = true;
    MotionState onGround = kernel.step(body, new KernelFakes.Input(), charged(1), TUNING).state();
    assertThat(onGround.phase()).isEqualTo(AgilityKernels.SPRINT_GROUND);

    body.onGround = false;
    MotionResult dashed = kernel.step(body, new KernelFakes.Input().press(dash), onGround, TUNING);
    assertThat(dashed.acted()).isTrue();
    assertThat(dashed.velocity().z()).isCloseTo(0.85D, within(1.0E-9D));
    assertThat(dashed.velocity().y()).isCloseTo(0.12D, within(1.0E-9D));
    assertThat(dashed.chargeSpend()).isEqualTo(1);

    MotionResult walkedOff = kernel.step(body, new KernelFakes.Input().press(dash), charged(1), TUNING);
    assertThat(walkedOff.acted()).isFalse();
  }

  @Test
  void slideGoesProneAndLosesSpeedByFloor() {
    Id slide = AgilityMotionIds.BIND_SLIDE;
    MotionAbility kernel = AgilityKernels.slide(slide);
    KernelFakes.Body body = new KernelFakes.Body();
    body.sprinting = true;

    MotionResult start = kernel.step(body, new KernelFakes.Input().press(slide), MotionState.IDLE, TUNING);
    assertThat(start.holdPose()).isEqualTo(Pose.SWIMMING);
    assertThat(start.state().phase()).isEqualTo(AgilityKernels.SLIDING);

    MotionResult stone = kernel.step(body, new KernelFakes.Input(), start.state(), TUNING);
    body.floor = Id.minecraft("packed_ice");
    MotionResult ice = kernel.step(body, new KernelFakes.Input(), start.state(), TUNING);
    body.floor = Id.minecraft("sand");
    MotionResult sand = kernel.step(body, new KernelFakes.Input(), start.state(), TUNING);
    assertThat(ice.velocity().z()).isGreaterThan(stone.velocity().z());
    assertThat(stone.velocity().z()).isGreaterThan(sand.velocity().z());
    assertThat(stone.holdPose()).isEqualTo(Pose.SWIMMING);
  }

  @Test
  void slideStaysProneUnderALowCeiling() {
    MotionAbility kernel = AgilityKernels.slide(AgilityMotionIds.BIND_SLIDE);
    KernelFakes.Body body = new KernelFakes.Body();
    body.solid = (Vec3 offset) -> offset.y() > 0.5D && offset.x() == 0.0D && offset.z() == 0.0D;
    MotionState spent = new MotionState(0, 0, AgilityKernels.SLIDING, 40, new Vec3(0.0D, 0.0D, 0.01D));

    MotionResult result = kernel.step(body, new KernelFakes.Input(), spent, TUNING);

    assertThat(result.holdPose()).isEqualTo(Pose.SWIMMING);
    assertThat(result.state().phase()).isEqualTo(AgilityKernels.SLIDING);
  }

  @Test
  void ladderSlideFollowsPitch() {
    MotionAbility kernel = AgilityKernels.ladderSlide();
    KernelFakes.Body body = new KernelFakes.Body();
    body.feet = Id.minecraft("ladder");
    body.onGround = false;
    KernelFakes.Input down = new KernelFakes.Input();
    down.look = new Vec3(0.0D, -0.9D, 0.3D);

    MotionResult result = kernel.step(body, down, MotionState.IDLE, TUNING);

    assertThat(result.velocity().y()).isCloseTo(-0.6D, within(1.0E-9D));
    assertThat(result.climbFall()).isCloseTo(0.6D, within(1.0E-9D));
    assertThat(result.displacement()).isNull();
    assertThat(result.cue().id()).isEqualTo(AgilityMotionIds.CUE_LADDER_SLIDE);

    KernelFakes.Input up = new KernelFakes.Input();
    up.look = new Vec3(0.0D, 0.9D, 0.3D);
    MotionResult climb = kernel.step(body, up, result.state(), TUNING);
    assertThat(climb.velocity().y()).isCloseTo(0.3D, within(1.0E-9D));
    assertThat(climb.climbFall()).isZero();

    KernelFakes.Input sneak = new KernelFakes.Input();
    sneak.actionsDown.add(VanillaAction.SNEAK);
    sneak.look = down.look;
    MotionResult held = kernel.step(body, sneak, result.state(), TUNING);
    assertThat(held.acted()).isFalse();
    assertThat(held.climbFall()).isZero();
    body.feet = Id.minecraft("air");
    assertThat(kernel.step(body, down, MotionState.IDLE, TUNING).acted()).isFalse();
  }

  @Test
  void vaultClearsAFenceAndALedge() {
    MotionAbility kernel = AgilityKernels.vault();
    KernelFakes.Body body = new KernelFakes.Body();
    KernelFakes.Input input = new KernelFakes.Input().action(VanillaAction.JUMP);
    input.forward = 1.0F;

    body.solid = (Vec3 offset) -> offset.z() > 0.3D && offset.y() < 1.0D;
    MotionResult ledge = kernel.step(body, input, MotionState.IDLE, TUNING);
    assertThat(ledge.acted()).isTrue();
    assertThat(ledge.velocity().y()).isCloseTo(0.5D, within(1.0E-9D));

    body.solid = (Vec3 offset) -> offset.z() > 0.3D && offset.y() < 1.5D;
    MotionResult fence = kernel.step(body, input, MotionState.IDLE, TUNING);
    assertThat(fence.velocity().y()).isCloseTo(0.62D, within(1.0E-9D));

    body.solid = (Vec3 offset) -> offset.z() > 0.85D && offset.y() < 1.5D;
    assertThat(kernel.step(body, input, MotionState.IDLE, TUNING).velocity().y()).isCloseTo(0.62D, within(1.0E-9D));
    body.solid = (Vec3 offset) -> offset.z() > 1.6D && offset.y() < 1.5D;
    assertThat(kernel.step(body, input, MotionState.IDLE, TUNING).acted()).isFalse();

    body.solid = (Vec3 offset) -> offset.z() > 0.3D;
    assertThat(kernel.step(body, input, MotionState.IDLE, TUNING).acted()).isFalse();
    body.solid = (Vec3 offset) -> false;
    assertThat(kernel.step(body, input, MotionState.IDLE, TUNING).acted()).isFalse();
  }

  @Test
  void vaultFiresOnTheTickTheJumpPressLiftedTheBody() {
    MotionAbility kernel = AgilityKernels.vault();
    KernelFakes.Body body = new KernelFakes.Body();
    KernelFakes.Input input = new KernelFakes.Input().action(VanillaAction.JUMP);
    input.forward = 1.0F;
    double rise = 0.42D;
    body.onGround = false;
    body.velocity = new Vec3(0.0D, 0.33D, 0.1D);
    body.ledge = rise;
    body.solid = (Vec3 offset) -> offset.y() < -rise || offset.z() > 0.3D && offset.y() + rise < 1.5D;

    MotionResult fence = kernel.step(body, input, MotionState.IDLE, TUNING);
    assertThat(fence.acted()).isTrue();
    assertThat(fence.velocity().y()).isCloseTo(0.62D, within(1.0E-9D));

    body.solid = (Vec3 offset) -> offset.y() < -rise;
    assertThat(kernel.step(body, input, MotionState.IDLE, TUNING).acted()).isFalse();

    body.solid = (Vec3 offset) -> offset.y() < -rise || offset.z() > 0.3D && offset.y() + rise < 1.5D;
    body.velocity = new Vec3(0.0D, -0.2D, 0.1D);
    assertThat(kernel.step(body, input, MotionState.IDLE, TUNING).acted()).isFalse();
    body.velocity = new Vec3(0.0D, 0.33D, 0.1D);
    body.ledge = -1.0D;
    assertThat(kernel.step(body, input, MotionState.IDLE, TUNING).acted()).isFalse();
  }

  @Test
  void kipUpFiresOnlyWhenArmed() {
    MotionAbility kernel = AgilityKernels.kipUp();
    KernelFakes.Body body = new KernelFakes.Body();
    KernelFakes.Input input = new KernelFakes.Input().action(VanillaAction.JUMP);

    assertThat(kernel.step(body, input, MotionState.IDLE, TUNING).acted()).isFalse();
    MotionResult armed = kernel.step(body, input, charged(1), TUNING);
    assertThat(armed.acted()).isTrue();
    assertThat(armed.chargeSpend()).isEqualTo(1);
    assertThat(armed.velocity().y()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void rollKeepsMomentumThroughTheLanding() {
    Id roll = AgilityMotionIds.BIND_ROLL;
    MotionAbility kernel = AgilityKernels.roll(roll);
    KernelFakes.Body body = new KernelFakes.Body();
    body.onGround = false;
    body.velocity = new Vec3(0.0D, -0.8D, 0.4D);
    KernelFakes.Input input = new KernelFakes.Input().hold(roll);

    MotionState armed = kernel.step(body, input, MotionState.IDLE, TUNING).state();
    assertThat(armed.phase()).isEqualTo(AgilityKernels.ARMED);

    body.onGround = true;
    body.velocity = Vec3.ZERO;
    MotionResult landed = kernel.step(body, input, armed, TUNING);
    assertThat(landed.acted()).isTrue();
    assertThat(landed.velocity().z()).isCloseTo(0.36D, within(1.0E-9D));
    assertThat(landed.velocity().y()).isZero();
    assertThat(landed.holdPose()).isNull();
  }

  @Test
  void sidestepMovesSidewaysWhenTheServerArmsIt() {
    MotionAbility kernel = AgilityKernels.sidestep();
    KernelFakes.Body body = new KernelFakes.Body();
    KernelFakes.Input input = new KernelFakes.Input();

    assertThat(kernel.step(body, input, MotionState.IDLE, TUNING).acted()).isFalse();
    MotionResult left = kernel.step(body, input, charged(1), TUNING);
    input.strafe = -1.0F;
    MotionResult right = kernel.step(body, input, charged(1), TUNING);
    assertThat(left.velocity().z()).isZero();
    assertThat(left.velocity().x()).isCloseTo(-right.velocity().x(), within(1.0E-9D));
    assertThat(Math.abs(left.velocity().x())).isCloseTo(0.24D, within(1.0E-9D));
  }

  @Test
  void skyrunnerAirJumpsAndDashesFromOnePool() {
    MotionAbility kernel = AgilityKernels.skyrunner(WALL, AgilityMotionIds.BIND_AIR_DASH);
    KernelFakes.Body body = new KernelFakes.Body();
    body.onGround = false;
    body.velocity = new Vec3(0.2D, -0.3D, 0.0D);

    MotionResult jumped = kernel.step(body, new KernelFakes.Input().action(VanillaAction.JUMP),
        charged(2), TUNING);
    assertThat(jumped.cue().id()).isEqualTo(AgilityMotionIds.CUE_SKY_BEAT);
    assertThat(jumped.cue().args().flag("air")).isTrue();
    assertThat(jumped.cue().args().vector("direction", Vec3.ZERO)).isEqualTo(body.velocity.withY(0));
    assertThat(jumped.velocity().x()).isCloseTo(0.2D, within(1.0E-9D));
    assertThat(jumped.velocity().y()).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(jumped.chargeSpend()).isEqualTo(1);

    MotionResult dashed = kernel.step(body, new KernelFakes.Input().press(AgilityMotionIds.BIND_AIR_DASH),
        charged(1), TUNING);
    assertThat(dashed.cue().id()).isEqualTo(AgilityMotionIds.CUE_DASH);
    assertThat(kernel.step(body, new KernelFakes.Input().press(AgilityMotionIds.BIND_AIR_DASH), charged(0),
        TUNING).acted()).isFalse();
  }

  @Test
  void grappleBitesAndSwingsOnALineThatNeverStretches() {
    MotionAbility kernel = AgilityKernels.grapple();
    KernelFakes.Body body = new KernelFakes.Body();
    body.solid = (Vec3 offset) -> offset.y() >= 6.0D;
    KernelFakes.Input fire = new KernelFakes.Input().action(VanillaAction.USE);
    fire.look = new Vec3(0.0D, 1.0D, 0.0D);

    MotionResult bit = kernel.step(body, fire, charged(1), TUNING);
    assertThat(bit.state().phase()).isEqualTo(AgilityKernels.SWINGING);
    assertThat(bit.state().memory().y()).isCloseTo(64.9D + 6.0D, within(1.0E-9D));

    body.onGround = false;
    body.velocity = new Vec3(0.3D, -0.5D, 0.0D);
    MotionResult swung = kernel.step(body, new KernelFakes.Input().action(VanillaAction.USE), bit.state(), TUNING);
    assertThat(swung.velocity().y()).isZero();
    assertThat(swung.velocity().x()).isCloseTo(0.3D, within(1.0E-9D));

    MotionResult released = kernel.step(body, new KernelFakes.Input(), bit.state(), TUNING);
    assertThat(released.state().phase()).isEqualTo(AgilityKernels.IDLE);
    assertThat(released.cue().id()).isEqualTo(AgilityMotionIds.CUE_GRAPPLE_RELEASE);
  }

  @Test
  void pitonHangHoldsStillThenJumpsOffOnRelease() {
    Id bind = AgilityMotionIds.BIND_WALL_JUMP;
    MotionAbility kernel = AgilityKernels.wallJump(bind);
    KernelFakes.Body body = new KernelFakes.Body();
    body.onGround = false;
    body.velocity = new Vec3(0.0D, -0.4D, 0.0D);
    MotionState hanging = MotionState.IDLE.withCharges(1).enter(AgilityKernels.PITON, new Vec3(1.0D, 65.0D, 1.0D));

    MotionResult held = kernel.step(body, new KernelFakes.Input().hold(bind), hanging, MotionTuning.ofLevel(1));
    assertThat(held.acted()).isTrue();
    assertThat(held.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(held.gravityScale()).isEqualTo(0.0D);
    assertThat(held.state().phase()).isEqualTo(AgilityKernels.PITON);

    MotionResult jumped = kernel.step(body, new KernelFakes.Input().release(bind), held.state(), MotionTuning.ofLevel(1));
    assertThat(jumped.acted()).isTrue();
    assertThat(jumped.velocity().y()).isCloseTo(0.62D, within(1.0E-9D));
    assertThat(jumped.state().phase()).isEqualTo(AgilityKernels.IDLE);
    assertThat(jumped.cue().id()).isEqualTo(AgilityMotionIds.CUE_AIR_JUMP);

    body.onGround = true;
    MotionResult landed = kernel.step(body, new KernelFakes.Input().hold(bind), hanging, MotionTuning.ofLevel(1));
    assertThat(landed.state().phase()).isEqualTo(AgilityKernels.IDLE);
  }

  @Test
  void mountLeapLaunchesOnlyAGroundedSteeredMountOnTheJumpPress() {
    MotionAbility kernel = AgilityKernels.mountLeap();
    MotionTuning tuning = new MotionTuning(2, Map.of("launch", 0.9D, "cooldown", 40.0D));
    KernelFakes.Body body = new KernelFakes.Body();
    KernelFakes.Input jump = new KernelFakes.Input().action(VanillaAction.JUMP);

    assertThat(kernel.mounted()).isTrue();
    assertThat(kernel.step(body, jump, charged(1), tuning).acted()).isFalse();

    body.riding = true;
    assertThat(kernel.step(body, new KernelFakes.Input(), charged(1), tuning).acted()).isFalse();
    assertThat(kernel.step(body, jump, charged(0), tuning).acted()).isFalse();

    MotionResult leapt = kernel.step(body, jump, charged(1), tuning);
    assertThat(leapt.acted()).isTrue();
    assertThat(leapt.velocity().y()).isEqualTo(0.9D);
    assertThat(leapt.state().cooldownTicks()).isEqualTo(40);

    body.onGround = false;
    assertThat(kernel.step(body, jump, charged(1), tuning).acted()).isFalse();
  }
}

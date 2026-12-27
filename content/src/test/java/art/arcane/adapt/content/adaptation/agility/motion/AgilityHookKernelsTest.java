package art.arcane.adapt.content.adaptation.agility.motion;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.motion.WallContact;
import art.arcane.adapt.content.adaptation.agility.WallJumpKernel;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class AgilityHookKernelsTest {
  private static final MotionTuning TUNING = MotionTuning.ofLevel(1);
  private static final Id BIND = AgilityMotionIds.BIND_SUPER_JUMP;

  private static MotionState charged(int charges) {
    return MotionState.IDLE.withCharges(charges);
  }

  private static KernelFakes.Body airborne(Vec3 velocity) {
    KernelFakes.Body body = new KernelFakes.Body();
    body.onGround = false;
    body.velocity = velocity;
    return body;
  }

  @Test
  void hangHoldsWithoutGravityUntilASneakPress() {
    MotionAbility kernel = AgilityKernels.hang();
    KernelFakes.Body body = airborne(new Vec3(0.1D, -0.6D, 0D));

    MotionResult started = kernel.step(body, new KernelFakes.Input(), charged(1), TUNING);
    MotionResult held = kernel.step(body, new KernelFakes.Input(), started.state(), TUNING);
    MotionResult dropped = kernel.step(body, new KernelFakes.Input().action(VanillaAction.SNEAK), held.state(), TUNING);

    assertThat(started.acted()).isTrue();
    assertThat(started.chargeSpend()).isEqualTo(1);
    assertThat(started.gravityScale()).isZero();
    assertThat(held.velocity().y()).isCloseTo(-0.02D, within(1.0E-9D));
    assertThat(dropped.acted()).isFalse();
    assertThat(dropped.state().phase()).isEqualTo(AgilityKernels.IDLE);
  }

  @Test
  void runeGlideHoldsTheFallWhileSneaking() {
    MotionAbility kernel = AgilityKernels.runeGlide();
    KernelFakes.Body body = airborne(new Vec3(0D, -0.8D, 0D));

    MotionResult idle = kernel.step(body, new KernelFakes.Input(), charged(1), TUNING);
    MotionResult gliding = kernel.step(body, new KernelFakes.Input().action(VanillaAction.SNEAK), charged(1), TUNING);

    assertThat(idle.acted()).isFalse();
    assertThat(gliding.velocity().y()).isCloseTo(-0.08D, within(1.0E-9D));
    assertThat(gliding.velocity().z()).isGreaterThan(0D);
  }

  @Test
  void waterRunKeepsSprintingFeetOnTheSurface() {
    MotionAbility kernel = AgilityKernels.waterRun();
    KernelFakes.Body body = airborne(new Vec3(0.3D, -0.2D, 0D));
    body.floor = Id.minecraft("water");
    body.sprinting = true;

    MotionResult running = kernel.step(body, new KernelFakes.Input(), charged(1), TUNING);
    body.sprinting = false;
    MotionResult walking = kernel.step(body, new KernelFakes.Input(), charged(1), TUNING);

    assertThat(running.velocity().y()).isZero();
    assertThat(running.gravityScale()).isZero();
    assertThat(walking.acted()).isFalse();
  }

  @Test
  void driftCapsTheFallWhileTheBindingIsHeld() {
    MotionAbility kernel = AgilityKernels.drift(BIND);
    KernelFakes.Body body = airborne(new Vec3(0.4D, -0.5D, 0D));

    MotionResult started = kernel.step(body, new KernelFakes.Input().hold(BIND), charged(1), TUNING);
    MotionResult released = kernel.step(body, new KernelFakes.Input(), started.state(), TUNING);

    assertThat(started.velocity().y()).isCloseTo(-0.08D, within(1.0E-9D));
    assertThat(started.velocity().x()).isCloseTo(0.4D, within(1.0E-9D));
    assertThat(started.state().phase()).isEqualTo(AgilityKernels.DRIFTING);
    assertThat(released.state().phase()).isEqualTo(AgilityKernels.IDLE);
  }

  @Test
  void aYieldingDashLeavesASneakingPressAlone() {
    MotionAbility kernel = AgilityKernels.airDash(AgilityMotionIds.BIND_AIR_DASH);
    KernelFakes.Body body = new KernelFakes.Body();
    body.sprinting = true;
    MotionState sprinting = kernel.step(body, new KernelFakes.Input(), charged(1), TUNING).state();
    body.onGround = false;
    MotionTuning yielding = new MotionTuning(1, Map.of("yieldSneak", 1.0D));

    MotionResult refused = kernel.step(body, new KernelFakes.Input().press(AgilityMotionIds.BIND_AIR_DASH)
        .action(VanillaAction.SNEAK), sprinting, yielding);
    MotionResult dashed = kernel.step(body, new KernelFakes.Input().press(AgilityMotionIds.BIND_AIR_DASH), sprinting,
        yielding);

    assertThat(refused.acted()).isFalse();
    assertThat(dashed.acted()).isTrue();
  }

  @Test
  void aSneakPressInTheAirNeitherJumpsNorSpendsForSkyrunner() {
    MotionAbility kernel = AgilityKernels.skyrunner(AgilityMotionIds.BIND_WALL_JUMP, AgilityMotionIds.BIND_AIR_DASH);
    KernelFakes.Body body = airborne(new Vec3(0D, -0.5D, 0D));

    MotionResult sneaked = kernel.step(body, new KernelFakes.Input().action(VanillaAction.SNEAK)
        .press(AgilityMotionIds.BIND_SUPER_JUMP).press(AgilityMotionIds.BIND_WALL_JUMP), charged(2), TUNING);

    assertThat(sneaked.acted()).isFalse();
    assertThat(sneaked.chargeSpend()).isZero();
    assertThat(sneaked.state().charges()).isEqualTo(2);
  }

  @Test
  void grantedSurfacesLatchTheWallKernel() {
    Map<String, Double> scalars = new HashMap<>(WallJumpKernel.scalars(List.of(new Box(1.0D, 64.0D, 0.0D, 2.0D, 66.0D, 1.0D))));
    MotionTuning tuning = new MotionTuning(1, scalars);
    KernelFakes.Body body = airborne(new Vec3(0D, -0.3D, 0D));

    Optional<WallContact> contact = WallJumpKernel.surface(body, tuning, 0.35D);
    MotionResult latched = AgilityKernels.wallJump(AgilityMotionIds.BIND_WALL_JUMP)
        .step(body, new KernelFakes.Input().hold(AgilityMotionIds.BIND_WALL_JUMP), charged(1), tuning);

    assertThat(contact).isPresent();
    assertThat(contact.get().normal()).isEqualTo(new Vec3(-1D, 0D, 0D));
    assertThat(latched.state().phase()).isEqualTo(AgilityKernels.LATCHED);
    assertThat(WallJumpKernel.surface(body, TUNING, 0.35D)).isEmpty();
  }

  @Test
  void aDashCurvesOntoTheGrantedTargetThenReleasesTheDashPhase() {
    MotionAbility kernel = AgilityKernels.airDash(AgilityMotionIds.BIND_AIR_DASH);
    KernelFakes.Body body = new KernelFakes.Body();
    body.sprinting = true;
    MotionState sprinting = kernel.step(body, new KernelFakes.Input(), charged(2), TUNING).state();
    body.onGround = false;
    MotionTuning homing = new MotionTuning(1, Map.of("homeTurn", 0.2D, "homeX", 6.5D, "homeZ", 0.5D, "homeReach", 1.0D));

    MotionResult dashed = kernel.step(body, new KernelFakes.Input().press(AgilityMotionIds.BIND_AIR_DASH), sprinting, homing);
    body.velocity = new Vec3(0D, -0.1D, 0.8D);
    MotionResult curved = kernel.step(body, new KernelFakes.Input(), dashed.state(), homing);
    body.solid = (Vec3 offset) -> true;
    MotionResult blocked = kernel.step(body, new KernelFakes.Input(), curved.state(), homing);

    assertThat(dashed.state().phase()).isEqualTo(AgilityKernels.HOMING);
    assertThat(curved.velocity().x()).isGreaterThan(0D);
    assertThat(curved.velocity().y()).isCloseTo(-0.1D, within(1.0E-9D));
    assertThat(Math.hypot(curved.velocity().x(), curved.velocity().z())).isCloseTo(0.8D, within(1.0E-9D));
    assertThat(blocked.acted()).isFalse();
    assertThat(blocked.state().phase()).isEqualTo(AgilityKernels.SPRINT_AIR);
  }

  @Test
  void plantBlocksBesideTheBodyCountAsAWall() {
    KernelFakes.Body body = airborne(Vec3.ZERO);
    body.feet = Id.minecraft("sugar_cane");

    assertThat(AgilityKernels.plantWall(body, 0.35D)).isPresent();
    body.feet = Id.minecraft("air");
    assertThat(AgilityKernels.plantWall(body, 0.35D)).isEmpty();

    MotionAbility kernel = AgilityKernels.wallJump(BIND);
    body.feet = Id.minecraft("sugar_cane");
    MotionTuning plants = new MotionTuning(1, Map.of("plantLatch", 1.0D));
    assertThat(kernel.step(body, new KernelFakes.Input().hold(BIND), charged(1), TUNING).acted()).isFalse();
    assertThat(kernel.step(body, new KernelFakes.Input().hold(BIND), charged(1), plants).state().phase())
        .isEqualTo(AgilityKernels.LATCHED);
  }

  @Test
  void aHeldLatchNeverSlipsLeavesTheVelocityAndKicksForFree() {
    MotionAbility kernel = AgilityKernels.wallJump(BIND);
    KernelFakes.Body body = airborne(new Vec3(0D, 0.2D, 0D));
    MotionState latched = MotionState.IDLE.withCharges(0).enter(AgilityKernels.LATCHED, new Vec3(-1D, 0D, 0D));
    MotionTuning held = new MotionTuning(1, Map.of("holdLatch", 1.0D));

    MotionResult slipped = kernel.step(body, new KernelFakes.Input().hold(BIND), latched, TUNING);
    MotionResult kept = kernel.step(body, new KernelFakes.Input().hold(BIND), latched, held);
    MotionResult refused = kernel.step(body, new KernelFakes.Input().release(BIND), latched, TUNING);
    MotionResult kicked = kernel.step(body, new KernelFakes.Input().release(BIND), latched, held);

    assertThat(slipped.state().phase()).isEqualTo(AgilityKernels.IDLE);
    assertThat(kept.state().phase()).isEqualTo(AgilityKernels.LATCHED);
    assertThat(kept.acted()).isFalse();
    assertThat(refused.acted()).isFalse();
    assertThat(kicked.acted()).isTrue();
    assertThat(kicked.chargeSpend()).isZero();
    assertThat(kicked.cue().id()).isEqualTo(AgilityMotionIds.CUE_WALL_KICK);
  }

  @Test
  void bridgeNamesTheBlockUnderTheNextStepOnlyWhereTheFloorEnds() {
    MotionAbility kernel = AgilityKernels.bridge();
    KernelFakes.Body body = new KernelFakes.Body();
    body.sprinting = true;
    body.velocity = new Vec3(0D, 0D, 0.3D);
    body.floor = Id.minecraft("air");

    MotionResult placed = kernel.step(body, new KernelFakes.Input(), charged(2), TUNING);
    body.floor = Id.minecraft("stone");
    MotionResult solid = kernel.step(body, new KernelFakes.Input(), charged(2), TUNING);

    assertThat(placed.chargeSpend()).isEqualTo(1);
    assertThat(placed.state().memory()).isEqualTo(new Vec3(0D, 63D, 1D));
    assertThat(solid.acted()).isFalse();
  }
}

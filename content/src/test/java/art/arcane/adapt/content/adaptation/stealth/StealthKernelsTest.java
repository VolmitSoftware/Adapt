package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.adaptation.KernelFixture;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StealthKernelsTest {
  private static final MotionTuning LEVEL = MotionTuning.ofLevel(1);

  private static KernelFixture.Input sneakingForward() {
    KernelFixture.Input input = new KernelFixture.Input();
    input.down.add(VanillaAction.SNEAK);
    input.forward = 1.0F;
    return input;
  }

  @Test
  void aOneBlockRiseAheadLiftsTheSneakingPlayer() {
    KernelFixture.Body body = new KernelFixture.Body();
    body.solid = (Vec3 offset) -> offset.x() > 0.0D && offset.y() < 1.0D;

    MotionResult result = StealthKernels.sneakStep().step(body, sneakingForward(), MotionState.IDLE, LEVEL);

    assertThat(result.acted()).isTrue();
    assertThat(result.velocity().y()).isPositive();
    assertThat(result.velocity().x()).isPositive();
  }

  @Test
  void aOneBlockLedgeIsWalkedDownButADeeperDropIsLeftToTheEdgeGuard() {
    KernelFixture.Body ledge = new KernelFixture.Body();
    ledge.solid = (Vec3 offset) -> offset.x() <= 0.0D ? offset.y() < 0.0D : offset.y() < -1.05D;
    MotionResult down = StealthKernels.sneakStep().step(ledge, sneakingForward(), MotionState.IDLE, LEVEL);
    assertThat(down.acted()).isTrue();
    assertThat(down.velocity().y()).isNegative();

    KernelFixture.Body cliff = new KernelFixture.Body();
    cliff.solid = (Vec3 offset) -> offset.x() <= 0.0D && offset.y() < 0.0D;
    assertThat(StealthKernels.sneakStep().step(cliff, sneakingForward(), MotionState.IDLE, LEVEL).acted()).isFalse();
  }

  @Test
  void stepsNeedSneakGroundAndInput() {
    KernelFixture.Body body = new KernelFixture.Body();
    body.solid = (Vec3 offset) -> offset.x() > 0.0D && offset.y() < 1.0D;
    MotionAbility step = StealthKernels.sneakStep();

    assertThat(step.step(body, new KernelFixture.Input(), MotionState.IDLE, LEVEL).acted()).isFalse();
    KernelFixture.Input standing = sneakingForward();
    standing.forward = 0.0F;
    assertThat(step.step(body, standing, MotionState.IDLE, LEVEL).acted()).isFalse();
    body.onGround = false;
    assertThat(step.step(body, sneakingForward(), MotionState.IDLE, LEVEL).acted()).isFalse();
  }

  @Test
  void aCrouchRightAfterASprintSlidesProneAndFades() {
    MotionAbility glide = StealthKernels.lowGlide();
    KernelFixture.Body body = new KernelFixture.Body();
    body.sprinting = true;
    body.velocity = new Vec3(0.4D, 0.0D, 0.0D);
    MotionState recent = glide.step(body, new KernelFixture.Input(), MotionState.IDLE, LEVEL).state();
    assertThat(recent.phase()).isEqualTo(StealthKernels.RECENT_SPRINT);

    body.sprinting = false;
    KernelFixture.Input crouch = new KernelFixture.Input();
    crouch.pressed.add(VanillaAction.SNEAK);
    MotionResult start = glide.step(body, crouch, recent, LEVEL);
    assertThat(start.acted()).isTrue();
    assertThat(start.holdPose()).isEqualTo(Pose.SWIMMING);
    assertThat(start.velocity().x()).isCloseTo(0.3D, org.assertj.core.api.Assertions.within(1.0E-9D));

    KernelFixture.Input held = new KernelFixture.Input();
    held.down.add(VanillaAction.SNEAK);
    MotionState state = start.state();
    for (int tick = 0; tick < 80 && state.phase() == StealthKernels.GLIDING; tick++) {
      state = glide.step(body, held, state, LEVEL).state();
    }
    assertThat(state.phase()).isEqualTo(StealthKernels.IDLE);
  }

  @Test
  void aCrouchLongAfterTheSprintDoesNothing() {
    MotionAbility glide = StealthKernels.lowGlide();
    MotionState stale = new MotionState(0, 0, StealthKernels.RECENT_SPRINT, 7, new Vec3(0.4D, 0.0D, 0.0D));
    KernelFixture.Input crouch = new KernelFixture.Input();
    crouch.pressed.add(VanillaAction.SNEAK);

    MotionResult result = glide.step(new KernelFixture.Body(), crouch, stale, LEVEL);

    assertThat(result.acted()).isFalse();
    assertThat(result.state().phase()).isEqualTo(StealthKernels.IDLE);
  }
}

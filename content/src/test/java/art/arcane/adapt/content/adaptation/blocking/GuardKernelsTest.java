package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class GuardKernelsTest {
  private static final MotionTuning TUNING = MotionTuning.ofLevel(1);

  @Test
  void bashNeverLungesFromASwingWithoutACharge() {
    MotionAbility bash = GuardKernels.bashLunge();
    FakeMotion.Body body = FakeMotion.body();
    body.onGround = false;
    body.sprinting = true;
    FakeMotion.Input swing = FakeMotion.input();
    swing.pressed.add(VanillaAction.ATTACK);

    MotionResult airborne = bash.step(body, swing, MotionState.IDLE, TUNING);
    body.onGround = true;
    MotionResult landed = bash.step(body, FakeMotion.input(), airborne.state(), TUNING);

    assertThat(airborne.acted()).isFalse();
    assertThat(landed.acted()).isFalse();
    assertThat(landed.state().phase()).isEqualTo(GuardKernels.IDLE);
  }

  @Test
  void aChargedBashLungesAlongTheLookAndSpendsTheCharge() {
    MotionAbility bash = GuardKernels.bashLunge();
    FakeMotion.Body body = FakeMotion.body();
    body.onGround = false;
    FakeMotion.Input input = FakeMotion.input();
    input.look = new Vec3(1.0D, -0.5D, 0.0D);

    MotionResult lunge = bash.step(body, input, MotionState.IDLE.withCharges(1), TUNING);

    assertThat(lunge.acted()).isTrue();
    assertThat(lunge.chargeSpend()).isEqualTo(1);
    assertThat(lunge.velocity().x()).isCloseTo(0.85D, within(1.0E-9D));
    assertThat(lunge.velocity().z()).isCloseTo(0.0D, within(1.0E-9D));
    assertThat(lunge.cue()).isNotNull();
    assertThat(lunge.state().phase()).isEqualTo(GuardKernels.LUNGING);
    assertThat(lunge.state().cooldownTicks()).isPositive();
  }

  @Test
  void lungeFadesOutAndReturnsToIdle() {
    MotionAbility bash = GuardKernels.bashLunge();
    FakeMotion.Body body = FakeMotion.body();
    MotionState state = new MotionState(0, 20, GuardKernels.LUNGING, 0, new Vec3(0.0D, 0.0D, 1.0D));
    double last = Double.MAX_VALUE;
    for (int tick = 0; tick < 3; tick++) {
      MotionResult result = bash.step(body, FakeMotion.input(), state, TUNING);
      assertThat(result.velocity().z()).isLessThan(last);
      last = result.velocity().z();
      state = result.state();
    }
    MotionResult done = bash.step(body, FakeMotion.input(), state, TUNING);
    assertThat(done.acted()).isFalse();
    assertThat(done.state().phase()).isEqualTo(GuardKernels.IDLE);
  }

  @Test
  void wingJumpReportsAJumpInTheAirButNotATakeoff() {
    MotionAbility wings = GuardKernels.wingJump();
    FakeMotion.Body body = FakeMotion.body();
    FakeMotion.Input jump = FakeMotion.input();
    jump.pressed.add(VanillaAction.JUMP);
    MotionResult takeoff = wings.step(body, jump, MotionState.IDLE, TUNING);

    body.onGround = false;
    body.velocity = new Vec3(0.1D, -0.4D, 0.0D);
    MotionResult offLedge = wings.step(body, jump, MotionState.IDLE, TUNING);
    MotionState state = offLedge.state();
    for (int tick = 0; tick < GuardKernels.AIRBORNE_TICKS; tick++) {
      state = wings.step(body, FakeMotion.input(), state, TUNING).state();
    }
    MotionResult pressed = wings.step(body, jump, state, TUNING);

    assertThat(takeoff.acted()).isFalse();
    assertThat(offLedge.acted()).isFalse();
    assertThat(pressed.acted()).isTrue();
    assertThat(pressed.velocity()).isEqualTo(body.velocity);
    assertThat(wings.step(body, jump, pressed.state(), TUNING).acted()).isFalse();
  }

  @Test
  void wingJumpIgnoresASwimmingJump() {
    MotionAbility wings = GuardKernels.wingJump();
    FakeMotion.Body body = FakeMotion.body();
    body.onGround = false;
    body.velocity = new Vec3(0.0D, -0.1D, 0.0D);
    body.fluid = MotionBody.Fluid.WATER;
    FakeMotion.Input jump = FakeMotion.input();
    jump.pressed.add(VanillaAction.JUMP);
    MotionState state = new MotionState(0, 0, GuardKernels.ARMED, 10, Vec3.ZERO);

    assertThat(wings.step(body, jump, state, TUNING).acted()).isFalse();
  }

  @Test
  void chargedKernelsWaitForAChargeAndSpendIt() {
    FakeMotion.Body body = FakeMotion.body();
    FakeMotion.Input input = FakeMotion.input();
    for (MotionAbility kernel : new MotionAbility[] {GuardKernels.slip(), GuardKernels.blink(), GuardKernels.springBack()}) {
      assertThat(kernel.step(body, input, MotionState.IDLE, TUNING).acted()).isFalse();
      MotionResult fired = kernel.step(body, input, MotionState.IDLE.withCharges(1), TUNING);
      assertThat(fired.acted()).isTrue();
      assertThat(fired.chargeSpend()).isEqualTo(1);
      assertThat(kernel.step(body, input, fired.state(), TUNING).acted()).isFalse();
    }
  }

  @Test
  void springBackPushesAgainstTheLook() {
    MotionResult fired = GuardKernels.springBack().step(FakeMotion.body(), FakeMotion.input(),
        MotionState.IDLE.withCharges(1), TUNING);
    assertThat(fired.velocity().z()).isNegative();
    assertThat(fired.velocity().y()).isPositive();
  }

  @Test
  void slipFollowsTheStrafeKey() {
    FakeMotion.Input left = FakeMotion.input();
    left.strafe = 1.0F;
    MotionResult toLeft = GuardKernels.slip().step(FakeMotion.body(), left, MotionState.IDLE.withCharges(1), TUNING);
    MotionResult toRight = GuardKernels.slip().step(FakeMotion.body(), FakeMotion.input(),
        MotionState.IDLE.withCharges(1), TUNING);
    assertThat(toLeft.velocity().x()).isPositive();
    assertThat(toRight.velocity().x()).isNegative();
  }

  @Test
  void strideKeepsFullSpeedBehindTheShieldAndStepsUp() {
    MotionAbility stride = GuardKernels.stride();
    FakeMotion.Body body = FakeMotion.body();
    FakeMotion.Input input = FakeMotion.input();
    input.forward = 1.0F;
    assertThat(stride.step(body, input, MotionState.IDLE, TUNING).acted()).isFalse();

    input.down.add(VanillaAction.USE);
    MotionResult walk = stride.step(body, input, MotionState.IDLE, TUNING);
    assertThat(walk.velocity().z()).isCloseTo(0.215D, within(1.0E-9D));
    assertThat(walk.velocity().y()).isZero();

    body.solid = (Vec3 offset) -> offset.y() < 1.0D;
    MotionResult step = stride.step(body, input, MotionState.IDLE, TUNING);
    assertThat(step.velocity().y()).isCloseTo(0.42D, within(1.0E-9D));
  }

  @Test
  void flatHeadingIgnoresPitch() {
    Vec3 heading = GuardKernels.flat(new Vec3(3.0D, 9.0D, 4.0D));
    assertThat(heading.y()).isZero();
    assertThat(heading.length()).isCloseTo(1.0D, within(1.0E-9D));
    assertThat(GuardKernels.flat(new Vec3(0.0D, -1.0D, 0.0D))).isEqualTo(new Vec3(0.0D, 0.0D, 1.0D));
  }
}

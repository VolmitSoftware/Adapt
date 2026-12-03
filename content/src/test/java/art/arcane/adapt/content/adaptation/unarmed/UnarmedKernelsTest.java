package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.adaptation.KernelFixture;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class UnarmedKernelsTest {
  private static final Id PRIME = Id.adapt("unarmed/battering_arm");
  private static final MotionTuning LEVEL = MotionTuning.ofLevel(1);

  @Test
  void theLungeFiresOnlyOnAServerArmedChargeAndSpendsIt() {
    MotionAbility lunge = UnarmedKernels.lunge();
    KernelFixture.Body body = new KernelFixture.Body();
    KernelFixture.Input input = new KernelFixture.Input();
    body.sprinting = true;
    input.pressed.add(VanillaAction.ATTACK);

    assertThat(lunge.step(body, input, MotionState.IDLE, LEVEL).acted()).isFalse();

    KernelFixture.Input arming = new KernelFixture.Input();
    arming.bindingsPressed.add(PRIME);
    arming.down.add(VanillaAction.SNEAK);
    assertThat(lunge.step(body, arming, MotionState.IDLE, LEVEL).state().phase()).isEqualTo(UnarmedKernels.IDLE);

    MotionState armed = MotionState.IDLE.withCharges(1);
    MotionResult result = lunge.step(body, input, armed, LEVEL);
    assertThat(result.acted()).isTrue();
    assertThat(result.velocity().x()).isCloseTo(0.9D, within(1.0E-9D));
    assertThat(result.state().charges()).isZero();
    assertThat(result.state().cooldownTicks()).isEqualTo(20);

    MotionState spent = result.state().withCooldown(0);
    assertThat(lunge.step(body, input, spent, LEVEL).acted()).isFalse();
  }

  @Test
  void anArmedLungeLapsesAfterItsWindow() {
    MotionAbility lunge = UnarmedKernels.lunge();
    MotionState stale = new MotionState(1, 0, UnarmedKernels.PRIMED, 60, Vec3.ZERO);

    MotionResult result = lunge.step(new KernelFixture.Body(), new KernelFixture.Input(), stale, LEVEL);

    assertThat(result.state().phase()).isEqualTo(UnarmedKernels.IDLE);
    assertThat(result.state().charges()).isZero();
  }

  @Test
  void theSlamDrivesDownUntilTheGroundAndOnlyStartsWhileFalling() {
    MotionAbility slam = UnarmedKernels.slam();
    KernelFixture.Body body = new KernelFixture.Body();
    KernelFixture.Input input = new KernelFixture.Input();
    input.down.add(VanillaAction.SNEAK);
    input.pressed.add(VanillaAction.ATTACK);
    body.onGround = false;
    body.velocity = new Vec3(0.0D, 0.1D, 0.0D);

    assertThat(slam.step(body, input, MotionState.IDLE, LEVEL).acted()).isFalse();

    body.velocity = new Vec3(0.0D, -0.6D, 0.0D);
    MotionResult start = slam.step(body, input, MotionState.IDLE, LEVEL);
    assertThat(start.acted()).isTrue();
    assertThat(start.velocity().y()).isEqualTo(-1.6D);

    MotionResult falling = slam.step(body, new KernelFixture.Input(), start.state(), LEVEL);
    assertThat(falling.acted()).isTrue();

    body.onGround = true;
    MotionResult landed = slam.step(body, new KernelFixture.Input(), falling.state(), LEVEL);
    assertThat(landed.acted()).isFalse();
    assertThat(landed.state().phase()).isEqualTo(UnarmedKernels.IDLE);
    assertThat(landed.cue()).isNotNull();
  }

  @Test
  void anArmedImpulseSpendsTheServersChargeOnce() {
    MotionAbility rebound = UnarmedKernels.armed(-1.0D, 0.55D);
    KernelFixture.Body body = new KernelFixture.Body();
    KernelFixture.Input input = new KernelFixture.Input();

    assertThat(rebound.step(body, input, MotionState.IDLE, LEVEL).acted()).isFalse();

    MotionResult result = rebound.step(body, input, MotionState.IDLE.withCharges(1), LEVEL);
    assertThat(result.acted()).isTrue();
    assertThat(result.velocity().x()).isCloseTo(-0.75D, within(1.0E-9D));
    assertThat(result.velocity().y()).isEqualTo(0.55D);
    assertThat(result.chargeSpend()).isEqualTo(1);
    assertThat(rebound.step(body, input, result.state(), LEVEL).acted()).isFalse();
  }

  @Test
  void theBlinkCoversTheDistanceToTheChargedArrivalOverItsTicks() {
    MotionAbility blink = UnarmedKernels.blink();
    KernelFixture.Body body = new KernelFixture.Body();
    body.position = Vec3.ZERO;
    Vec3 arrival = new Vec3(6.0D, 0.0D, 0.0D);
    MotionState charged = new MotionState(1, 0, UnarmedKernels.IDLE, 0, arrival);

    assertThat(blink.step(body, new KernelFixture.Input(), MotionState.IDLE, LEVEL).acted()).isFalse();

    MotionResult first = blink.step(body, new KernelFixture.Input(), charged, LEVEL);
    assertThat(first.displacement().x()).isCloseTo(2.0D, within(1.0E-9D));
    assertThat(first.chargeSpend()).isEqualTo(1);
    assertThat(first.departure()).isEqualTo(Vec3.ZERO);

    body.position = new Vec3(2.0D, 0.0D, 0.0D);
    MotionResult second = blink.step(body, new KernelFixture.Input(), first.state(), LEVEL);
    assertThat(second.displacement().x()).isCloseTo(2.0D, within(1.0E-9D));

    body.position = new Vec3(4.0D, 0.0D, 0.0D);
    MotionResult last = blink.step(body, new KernelFixture.Input(), second.state(), LEVEL);
    assertThat(last.displacement().x()).isCloseTo(2.0D, within(1.0E-9D));
    assertThat(last.state().phase()).isEqualTo(UnarmedKernels.IDLE);
  }
}

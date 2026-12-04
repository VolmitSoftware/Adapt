package art.arcane.adapt.content.adaptation.kinetics.motion;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.adaptation.agility.motion.KernelFakes;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class KineticsKernelsTest {
  private static final MotionTuning TUNING = MotionTuning.ofLevel(2);

  @Test
  void moonHopAppliesTheFullHeightOnTheJumpTick() {
    MotionAbility kernel = KineticsKernels.moonHop();
    KernelFakes.Body body = new KernelFakes.Body();
    MotionTuning tuning = new MotionTuning(2, Map.of("jump", 0.5D, "hop", 0.2D, "gravity", 0.6D));

    MotionResult hop = kernel.step(body, new KernelFakes.Input().action(VanillaAction.JUMP),
        MotionState.IDLE, tuning);

    assertThat(hop.velocity().y()).isCloseTo(0.7D, within(1.0E-9D));
    assertThat(hop.gravityScale()).isCloseTo(0.6D, within(1.0E-9D));
    body.onGround = false;
    MotionResult floating = kernel.step(body, new KernelFakes.Input(), hop.state(), tuning);
    assertThat(floating.acted()).isFalse();
    assertThat(floating.gravityScale()).isCloseTo(0.6D, within(1.0E-9D));
    body.onGround = true;
    MotionResult landed = kernel.step(body, new KernelFakes.Input(), floating.state(), tuning);
    assertThat(landed.state().phase()).isEqualTo(KineticsKernels.IDLE);
    assertThat(landed.gravityScale()).isEqualTo(1.0D);
  }

  @Test
  void moonHopFloatOutlastsItsWindowOnlyWhileSneakIsHeld() {
    MotionAbility kernel = KineticsKernels.moonHop();
    KernelFakes.Body body = new KernelFakes.Body();
    MotionTuning tuning = new MotionTuning(2, Map.of("floatTicks", 2.0D, "holdTicks", 4.0D));
    MotionState floating = kernel.step(body, new KernelFakes.Input().action(VanillaAction.JUMP), MotionState.IDLE,
        tuning).state();
    body.onGround = false;

    MotionState held = floating;
    for (int tick = 0; tick < 4; tick++) {
      held = kernel.step(body, new KernelFakes.Input().action(VanillaAction.SNEAK), held, tuning).state();
    }
    assertThat(held.phase()).isEqualTo(KineticsKernels.FLOATING);

    MotionState released = floating;
    for (int tick = 0; tick < 3; tick++) {
      released = kernel.step(body, new KernelFakes.Input(), released, tuning).state();
    }
    assertThat(released.phase()).isEqualTo(KineticsKernels.IDLE);
  }

  @Test
  void skateBrakeTurnsShedSpeedIntoLiftOnlyWithAHopTuning() {
    MotionAbility kernel = KineticsKernels.skate();
    KernelFakes.Body body = new KernelFakes.Body();
    body.velocity = new Vec3(0.0D, 0.0D, 0.4D);
    KernelFakes.Input sneak = new KernelFakes.Input().action(VanillaAction.SNEAK);

    assertThat(kernel.step(body, sneak, MotionState.IDLE, TUNING).velocity().y()).isEqualTo(0.0D);
    MotionTuning hop = new MotionTuning(2, Map.of("brake", 0.5D, "hop", 1.0D, "hopMax", 0.42D));
    MotionResult skid = kernel.step(body, sneak, MotionState.IDLE, hop);
    assertThat(skid.velocity().y()).isCloseTo(0.2D, within(1.0E-9D));
    assertThat(kernel.step(body, sneak, skid.state(), hop).velocity().y()).isEqualTo(0.0D);
  }

  @Test
  void skateCoastsWhenKeysAreReleasedAndBrakesOnSneak() {
    MotionAbility kernel = KineticsKernels.skate();
    KernelFakes.Body body = new KernelFakes.Body();
    body.velocity = new Vec3(0.0D, 0.0D, 0.4D);
    KernelFakes.Input steering = new KernelFakes.Input();
    steering.forward = 1.0F;

    MotionState gliding = kernel.step(body, steering, MotionState.IDLE, TUNING).state();
    assertThat(gliding.phase()).isEqualTo(KineticsKernels.GLIDING);

    body.velocity = new Vec3(0.0D, 0.0D, 0.1D);
    MotionResult coast = kernel.step(body, new KernelFakes.Input(), gliding, TUNING);
    assertThat(coast.acted()).isTrue();
    assertThat(coast.velocity().z()).isCloseTo(0.384D, within(1.0E-9D));

    body.velocity = new Vec3(0.0D, 0.0D, 0.4D);
    MotionResult brake = kernel.step(body, new KernelFakes.Input().action(VanillaAction.SNEAK), gliding,
        TUNING);
    assertThat(brake.velocity().z()).isCloseTo(0.22D, within(1.0E-9D));
    assertThat(brake.cue().id()).isEqualTo(KineticsMotionIds.CUE_SKATE_BRAKE);
  }

  @Test
  void skateCoastThrowsSparksEveryFourTicksAlongTheGlide() {
    MotionAbility kernel = KineticsKernels.skate();
    KernelFakes.Body body = new KernelFakes.Body();
    body.velocity = new Vec3(0.0D, 0.0D, 0.4D);
    KernelFakes.Input steering = new KernelFakes.Input();
    steering.forward = 1.0F;
    MotionState state = kernel.step(body, steering, MotionState.IDLE, TUNING).state();

    int sparks = 0;
    for (int tick = 0; tick < 8; tick++) {
      MotionResult coast = kernel.step(body, new KernelFakes.Input(), state, TUNING);
      if (coast.cue() != null) {
        assertThat(coast.cue().id()).isEqualTo(KineticsMotionIds.CUE_SKATE);
        assertThat(coast.cue().args().vector("direction", Vec3.ZERO).z()).isGreaterThan(0.0D);
        sparks++;
      }
      state = coast.state();
    }

    assertThat(sparks).isEqualTo(2);
  }

  @Test
  void meteorAcceleratesToAnExactCapOnlyWhileArmed() {
    MotionAbility kernel = KineticsKernels.meteor();
    KernelFakes.Body body = new KernelFakes.Body();
    body.onGround = false;
    body.velocity = new Vec3(0.0D, -2.38D, 0.0D);

    assertThat(kernel.step(body, new KernelFakes.Input(), MotionState.IDLE, TUNING).acted()).isFalse();
    MotionResult dive = kernel.step(body, new KernelFakes.Input(), MotionState.IDLE.withCharges(1), TUNING);
    assertThat(dive.velocity().y()).isCloseTo(-2.4D, within(1.0E-9D));
    assertThat(dive.cue().id()).isEqualTo(KineticsMotionIds.CUE_METEOR);
    MotionResult next = kernel.step(body, new KernelFakes.Input(), dive.state(), TUNING);
    assertThat(next.cue()).isNull();
  }

  @Test
  void lungeAddsTravelOnTheAttackTick() {
    MotionAbility kernel = KineticsKernels.lunge();
    KernelFakes.Body body = new KernelFakes.Body();
    body.velocity = new Vec3(0.0D, 0.0D, 0.5D);
    KernelFakes.Input attack = new KernelFakes.Input().action(VanillaAction.ATTACK);

    assertThat(kernel.step(body, attack, MotionState.IDLE, TUNING).acted()).isFalse();
    MotionResult lunged = kernel.step(body, attack, MotionState.IDLE.withCharges(1), TUNING);
    assertThat(lunged.velocity().z()).isCloseTo(0.9D, within(1.0E-9D));
    assertThat(lunged.state().cooldownTicks()).isEqualTo(10);
  }

  @Test
  void chargeReportCarriesTheClientVelocityUnchanged() {
    MotionAbility kernel = KineticsKernels.chargeReport();
    KernelFakes.Body body = new KernelFakes.Body();
    body.velocity = new Vec3(0.3D, 0.0D, 0.4D);

    MotionResult report = kernel.step(body, new KernelFakes.Input().action(VanillaAction.ATTACK),
        MotionState.IDLE.withCharges(1), TUNING);

    assertThat(report.acted()).isTrue();
    assertThat(report.velocity()).isEqualTo(body.velocity);
  }

  @Test
  void mountLungeSurgesAlongTheHeadingOnceACharge() {
    MotionAbility kernel = KineticsKernels.mountLunge();
    assertThat(kernel.mounted()).isTrue();
    KernelFakes.Body body = new KernelFakes.Body();
    KernelFakes.Input input = new KernelFakes.Input();
    input.look = new Vec3(0.0D, -0.5D, 2.0D);
    MotionTuning tuning = new MotionTuning(2, Map.of("speed", 1.5D));

    MotionResult idle = kernel.step(body, input, MotionState.IDLE, tuning);
    assertThat(idle.acted()).isFalse();

    MotionResult surge = kernel.step(body, input, MotionState.IDLE.withCharges(1), tuning);
    assertThat(surge.acted()).isTrue();
    assertThat(surge.chargeSpend()).isEqualTo(1);
    assertThat(surge.velocity().z()).isCloseTo(1.5D, within(1.0E-9D));
    assertThat(surge.velocity().y()).isCloseTo(0.1D, within(1.0E-9D));
    assertThat(surge.cue().id()).isEqualTo(KineticsMotionIds.CUE_MOUNT_SURGE);
  }
}

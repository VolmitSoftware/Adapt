package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionKernels;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.value.Vec3;

/** Movement kernels of brewing's clouds and draughts. */
public final class BrewingKernels {
  static final int FALLING = 1;
  static final int BLINKING = 1;

  private BrewingKernels() {
  }

  /**
   * Bounces the body on the tick it lands after falling faster than {@code minFall} blocks a tick. Tuning
   * {@code bounce} overrides the upward speed.
   */
  public static MotionAbility springOnLanding(double minFall, double bounce) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      Vec3 velocity = body.velocity();
      if (!body.onGround()) {
        return MotionResult.pass(velocity.y() < -minFall ? aged.enter(FALLING, new Vec3(0.0D, velocity.y(), 0.0D)) : aged);
      }
      if (aged.phase() != FALLING) {
        return MotionResult.pass(aged);
      }
      double lift = tuning.scalar("bounce", bounce);
      return MotionResult.act(aged.enter(0, Vec3.ZERO), new Vec3(velocity.x(), lift, velocity.z()));
    };
  }

  /**
   * Updraft Cloud: a jump from the floor lifts the body to {@code lift} upward speed, keeping its sideways motion. Tuning
   * {@code lift} overrides the speed.
   */
  public static MotionAbility liftOnJump(double lift, int cooldownTicks) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (!input.pressed(VanillaAction.JUMP) || aged.cooldownTicks() > 0 || MotionKernels.takeoffRise(body) < 0.0D) {
        return MotionResult.pass(aged);
      }
      Vec3 velocity = body.velocity();
      double up = tuning.scalar("lift", lift);
      return MotionResult.act(aged.withCooldown(cooldownTicks), new Vec3(velocity.x(), Math.max(velocity.y(), up), velocity.z()));
    };
  }

  /**
   * Carries the body {@code distance} blocks along its look over {@code ticks} ticks without gravity, once per
   * charge the server grants. Stops early at a wall. Tuning can pin the reach and heading to the landing the server checked.
   */
  public static MotionAbility blink(double distance, int ticks) {
    int span = Math.max(1, ticks);
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      double speed = tuning.scalar("distance", distance) / span;
      if (aged.phase() != BLINKING) {
        if (aged.charges() <= 0 || aged.cooldownTicks() > 0) {
          return MotionResult.pass(aged);
        }
        Vec3 aim = input.look();
        Vec3 look = new Vec3(tuning.scalar("aimX", aim.x()), tuning.scalar("aimY", aim.y()),
            tuning.scalar("aimZ", aim.z())).normalize();
        Vec3 step = look.multiply(speed);
        return MotionResult.act(aged.enter(BLINKING, look), step)
            .withGravity(0.0D).spending(1);
      }
      Vec3 step = aged.memory().multiply(speed);
      if (aged.phaseTicks() >= span || body.collides(step.x(), step.y(), step.z())) {
        return MotionResult.act(aged.enter(0, Vec3.ZERO).withCooldown(span), aged.memory().multiply(0.2D));
      }
      return MotionResult.act(aged, step).withGravity(0.0D);
    };
  }
}

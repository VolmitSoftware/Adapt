package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/** Movement kernels the Axes and Pickaxes abilities declare. Pure: they read their arguments only. */
public final class AxeKernels {
  /** Phase of a kernel that is acting. */
  public static final int ACTIVE = 1;
  /** Phase of a pull that has arrived and holds the player in place. */
  public static final int HOLDING = 2;

  private AxeKernels() {
  }

  /**
   * A dive held on {@code binding} while falling: each tick adds the tuning's {@code accel} downward up to
   * {@code terminal}. The landing tick plays {@code landCue} with the blocks fallen as {@code fallen}.
   */
  public static MotionAbility dive(Id binding, Id landCue) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (body.onGround()) {
        if (aged.phase() != ACTIVE) {
          return MotionResult.pass(aged);
        }
        double fallen = Math.max(0D, aged.memory().y() - body.position().y());
        return MotionResult.act(aged.enter(0, Vec3.ZERO), body.velocity())
            .withCue(new FxCue(landCue, FxArgs.builder().number("fallen", fallen).build()));
      }
      Vec3 velocity = body.velocity();
      if (!input.down(binding) || velocity.y() >= 0D) {
        return MotionResult.pass(aged);
      }
      MotionState diving = aged.phase() == ACTIVE ? aged : aged.enter(ACTIVE, body.position());
      double accel = tuning.scalar("accel", 0.08D);
      double terminal = tuning.scalar("terminal", 3D);
      return MotionResult.act(diving, new Vec3(velocity.x(), Math.max(-terminal, velocity.y() - accel), velocity.z()));
    };
  }

  /**
   * A pull to a point the server sets in the tuning ({@code tx}, {@code ty}, {@code tz}, with {@code active} above 0):
   * a press of {@code binding} flies the player there at {@code speed} with gravity off, then holds them for
   * {@code hold} ticks or until the next press. A pull gives up after {@code maxTicks}.
   */
  public static MotionAbility pull(Id binding) {
    return pull(binding, false);
  }

  /**
   * {@link #pull(Id)} that starts as soon as the server arms a new target, with no input: the hold ends on its own
   * timer, and a target already pulled to does not pull again.
   */
  public static MotionAbility anchorPull() {
    return pull(null, true);
  }

  private static MotionAbility pull(@Nullable Id binding, boolean once) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (aged.phase() == 0) {
        Vec3 target = new Vec3(tuning.scalar("tx", 0D), tuning.scalar("ty", 0D), tuning.scalar("tz", 0D));
        if (tuning.scalar("active", 0D) <= 0D || aged.cooldownTicks() > 0
            || (binding != null && !input.pressed(binding)) || (once && target.equals(aged.memory()))) {
          return MotionResult.pass(aged);
        }
        aged = aged.enter(ACTIVE, target);
      }
      if (aged.phase() == HOLDING) {
        if (aged.phaseTicks() >= tuning.scalar("hold", 0D) || (binding != null && input.pressed(binding))) {
          return MotionResult.pass(done(aged, once, tuning));
        }
        return MotionResult.act(aged, Vec3.ZERO).withGravity(0D);
      }
      Vec3 offset = aged.memory().subtract(body.position());
      double distance = offset.length();
      if (distance <= tuning.scalar("arrive", 1.2D)) {
        MotionState next = tuning.scalar("hold", 0D) > 0D ? aged.enter(HOLDING, aged.memory()) : done(aged, once, tuning);
        return MotionResult.act(next, Vec3.ZERO).withGravity(0D);
      }
      if (aged.phaseTicks() > tuning.scalar("maxTicks", 40D)) {
        return MotionResult.pass(done(aged, once, tuning));
      }
      double speed = Math.min(distance, tuning.scalar("speed", 1.2D));
      return MotionResult.act(aged, offset.multiply(speed / distance)).withGravity(0D);
    };
  }

  /** Back to idle on the cooldown; a one-shot pull remembers its target so the same anchor never pulls twice. */
  private static MotionState done(MotionState state, boolean once, MotionTuning tuning) {
    return state.enter(0, once ? state.memory() : Vec3.ZERO).withCooldown((int) tuning.scalar("cooldown", 10D));
  }

  /**
   * A push along the look direction the tick the body starts sprinting, by any means: {@code speed} forward and
   * {@code lift} up, then {@code cooldown} ticks. Phase {@link #ACTIVE} marks a sprint already under way.
   */
  public static MotionAbility sprintBurst() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      boolean sprinting = body.sprinting();
      boolean started = sprinting && aged.phase() != ACTIVE;
      MotionState tracked = sprinting == (aged.phase() == ACTIVE) ? aged : aged.enter(sprinting ? ACTIVE : 0, Vec3.ZERO);
      if (!started || tracked.cooldownTicks() > 0 || tuning.scalar("active", 1D) <= 0D) {
        return MotionResult.pass(tracked);
      }
      Vec3 look = input.look();
      double speed = tuning.scalar("speed", 0.8D);
      Vec3 velocity = new Vec3(look.x() * speed, body.velocity().y() + tuning.scalar("lift", 0.1D), look.z() * speed);
      return MotionResult.act(tracked.withCooldown((int) tuning.scalar("cooldown", 20D)), velocity);
    };
  }

  /** While the tuning's {@code active} is above 0, a fall never goes faster than {@code maxFall} blocks a tick. */
  public static MotionAbility cushion() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      Vec3 velocity = body.velocity();
      double maxFall = tuning.scalar("maxFall", 0.5D);
      if (tuning.scalar("active", 0D) <= 0D || body.onGround() || velocity.y() >= -maxFall) {
        return MotionResult.pass(aged);
      }
      return MotionResult.act(aged, new Vec3(velocity.x(), -maxFall, velocity.z()));
    };
  }
}

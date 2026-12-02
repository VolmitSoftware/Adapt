package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Objects;

/**
 * Hunter's movement kernels. None has a key: the server arms one with a charge when a hit sets it off, and the
 * client runs it on its next tick against its own collision.
 */
public final class HunterKernels {
  static final int BURSTING = 1;
  private static final double STILL = 1.0E-4D;

  /** Where an armed impulse points. */
  public enum Aim {
    /** Along the knockback the hit just gave, else away from the look. */
    AWAY_FROM_HIT,
    /** Along the look, for a swimmer. */
    SWIM,
    /** At the point in tunings {@code tx}, {@code ty}, {@code tz}, blended with the look. */
    TARGET
  }

  private HunterKernels() {
  }

  /**
   * The struck speed burst of Speed and Blood Frenzy. A charge starts it at tuning {@code base} speed; each tick it
   * gains {@code accel} up to {@code max} along the player's movement input, or loses {@code brake} without input,
   * and ends below {@code stop} or after {@code duration} ticks. Vertical velocity stays the body's own.
   */
  public static MotionAbility burst(Id cue) {
    Objects.requireNonNull(cue, "cue");
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      boolean starting = aged.phase() != BURSTING && aged.charges() > 0;
      if (aged.phase() != BURSTING && !starting) {
        return MotionResult.pass(aged);
      }
      double speed = starting ? tuning.scalar("base", 0.3D) : aged.memory().x();
      if (!starting && aged.phaseTicks() > tuning.scalar("duration", 40.0D)) {
        return MotionResult.pass(aged.enter(0, Vec3.ZERO));
      }
      Vec3 heading = heading(input);
      if (heading == null) {
        speed -= tuning.scalar("brake", 0.08D);
        if (speed < tuning.scalar("stop", 0.05D)) {
          return MotionResult.pass(aged.enter(0, Vec3.ZERO));
        }
        Vec3 drift = horizontal(body.velocity());
        heading = drift.lengthSquared() < STILL ? horizontal(input.look()) : drift;
        if (heading.lengthSquared() < STILL) {
          return MotionResult.pass(aged.enter(0, Vec3.ZERO));
        }
        heading = heading.normalize();
      } else {
        speed = Math.min(tuning.scalar("max", 0.6D), speed + tuning.scalar("accel", 0.04D));
      }
      MotionState next = starting ? aged.enter(BURSTING, new Vec3(speed, 0.0D, 0.0D)).withCharges(aged.charges() - 1)
          : new MotionState(aged.charges(), aged.cooldownTicks(), BURSTING, aged.phaseTicks(),
          new Vec3(speed, 0.0D, 0.0D));
      MotionResult result = MotionResult.act(next, heading.multiply(speed).withY(body.velocity().y()));
      return starting ? result.withCue(FxCue.of(cue)) : result;
    };
  }

  /**
   * One push when a charge arrives: tuning {@code speed} along {@code aim}, plus {@code lift}. A swim impulse needs
   * water, and a target impulse needs tuning {@code target} above 0.
   */
  public static MotionAbility armedImpulse(Aim aim, Id cue) {
    Objects.requireNonNull(aim, "aim");
    Objects.requireNonNull(cue, "cue");
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (aged.charges() <= 0) {
        return MotionResult.pass(aged);
      }
      MotionState spent = aged.withCharges(aged.charges() - 1);
      Vec3 direction = direction(aim, body, input, tuning);
      if (direction == null) {
        return MotionResult.pass(spent);
      }
      Vec3 push = direction.multiply(tuning.scalar("speed", 0.8D)).add(0.0D, tuning.scalar("lift", 0.0D), 0.0D);
      Vec3 velocity = aim == Aim.SWIM ? push : push.add(0.0D, Math.max(0.0D, body.velocity().y()), 0.0D);
      return MotionResult.act(spent, velocity).withCue(FxCue.of(cue));
    };
  }

  private static Vec3 direction(Aim aim, MotionBody body, MotionInput input, MotionTuning tuning) {
    switch (aim) {
      case SWIM:
        return body.fluid() == MotionBody.Fluid.WATER && input.look().lengthSquared() > STILL
            ? input.look().normalize() : null;
      case TARGET:
        if (tuning.scalar("target", 0.0D) <= 0.0D) {
          return null;
        }
        Vec3 at = new Vec3(tuning.scalar("tx", 0.0D), tuning.scalar("ty", 0.0D), tuning.scalar("tz", 0.0D));
        Vec3 toward = horizontal(at.subtract(body.position()));
        if (toward.lengthSquared() < STILL) {
          return null;
        }
        Vec3 blended = toward.normalize().multiply(0.75D).add(horizontal(input.look()).multiply(0.25D));
        return blended.lengthSquared() < STILL ? toward.normalize() : blended.normalize();
      default:
        Vec3 knock = horizontal(body.velocity());
        Vec3 away = knock.lengthSquared() > STILL ? knock : horizontal(input.look()).multiply(-1.0D);
        return away.lengthSquared() < STILL ? null : away.normalize();
    }
  }

  /** The horizontal direction of the movement input, rotated by the look; null with no input. */
  static Vec3 heading(MotionInput input) {
    float forward = input.forward();
    float strafe = input.strafe();
    if (Math.abs(forward) < STILL && Math.abs(strafe) < STILL) {
      return null;
    }
    Vec3 ahead = horizontal(input.look());
    if (ahead.lengthSquared() < STILL) {
      return null;
    }
    ahead = ahead.normalize();
    Vec3 left = new Vec3(ahead.z(), 0.0D, -ahead.x());
    Vec3 wanted = ahead.multiply(forward).add(left.multiply(strafe));
    return wanted.lengthSquared() < STILL ? null : wanted.normalize();
  }

  private static Vec3 horizontal(Vec3 vector) {
    return new Vec3(vector.x(), 0.0D, vector.z());
  }
}

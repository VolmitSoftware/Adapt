package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Movement kernels of Architect's blocks: the elevator ride and the foundation bounce. */
public final class ArchitectKernels {
  static final int RIDING = 1;
  static final int FALLING = 1;
  static final double FEET = -0.5D;
  /**
   * A ride passes through the elevator it leaves and the one it reaches; each riding tick keeps that open, sinking
   * through the floor it stood on when going down, and the arrival tick closes it so the rider stands on the destination.
   */
  private static final int RIDE_PHASE_TICKS = 1;

  private ArchitectKernels() {
  }

  /**
   * Rides the open column from the elevator under the feet to the next one above on a Jump press (with Sneak held
   * when tuning {@code sneakAscent} is above 0), or below on a Sneak press, at tuning {@code speed} blocks a tick, without gravity. Tuning {@code range} caps the search.
   * A column with anything but air in it is left to the server's teleport.
   */
  public static MotionAbility elevatorRide(Id elevator, double speed, int range) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      double pace = Math.max(0.1D, tuning.scalar("speed", speed));
      if (aged.phase() == RIDING) {
        double total = aged.memory().y();
        double done = aged.phaseTicks() * pace;
        double left = Math.abs(total) - done;
        if (left <= pace) {
          return MotionResult.act(aged.enter(0, Vec3.ZERO).withCooldown(4), new Vec3(0.0D, Math.signum(total) * Math.max(0.0D, left), 0.0D))
              .withGravity(0.0D);
        }
        return MotionResult.act(aged, new Vec3(0.0D, Math.signum(total) * pace, 0.0D)).withGravity(0.0D)
            .phasing(RIDE_PHASE_TICKS).sinking();
      }
      if (aged.cooldownTicks() > 0 || !body.onGround() || !elevator.equals(body.blockAt(0.0D, FEET, 0.0D))) {
        return MotionResult.pass(aged);
      }
      int reach = (int) Math.max(2, tuning.scalar("range", range));
      int rise = 0;
      if (input.pressed(VanillaAction.JUMP)
          && (tuning.scalar("sneakAscent", 0.0D) <= 0.0D || input.down(VanillaAction.SNEAK))) {
        rise = above(body, elevator, reach);
      } else if (input.pressed(VanillaAction.SNEAK)) {
        rise = -below(body, elevator, reach);
      }
      if (rise == 0) {
        return MotionResult.pass(aged);
      }
      return MotionResult.act(aged.enter(RIDING, new Vec3(0.0D, rise, 0.0D)), new Vec3(0.0D, Math.signum(rise) * pace, 0.0D))
          .withGravity(0.0D).phasing(RIDE_PHASE_TICKS).sinking();
    };
  }

  /** Blocks to rise to stand on the next elevator above through open air, or 0. */
  static int above(MotionBody body, Id elevator, int reach) {
    for (int rise = 1; rise <= reach; rise++) {
      Id at = body.blockAt(0.0D, rise + FEET, 0.0D);
      if (elevator.equals(at)) {
        return air(body, rise + 1) && air(body, rise + 2) ? rise : 0;
      }
      if (!at.isAir()) {
        return 0;
      }
    }
    return 0;
  }

  /** Blocks to drop to stand on the next elevator below through open air, or 0. */
  static int below(MotionBody body, Id elevator, int reach) {
    for (int drop = 1; drop <= reach; drop++) {
      Id at = body.blockAt(0.0D, FEET - drop, 0.0D);
      if (elevator.equals(at)) {
        return drop >= 3 ? drop : 0;
      }
      if (!at.isAir()) {
        return 0;
      }
    }
    return 0;
  }

  private static boolean air(MotionBody body, int rise) {
    return body.blockAt(0.0D, rise + FEET, 0.0D).isAir();
  }

  /**
   * Bounces the body on the tick it lands on {@code block} after falling faster than {@code minFall} blocks a tick,
   * keeping {@code keep} of the fall speed and at least tuning {@code bounce}.
   */
  public static MotionAbility bounceOn(Id block, double minFall, double bounce, double keep) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      Vec3 velocity = body.velocity();
      if (!body.onGround()) {
        return MotionResult.pass(velocity.y() < -minFall ? aged.enter(FALLING, new Vec3(0.0D, velocity.y(), 0.0D)) : aged);
      }
      if (aged.phase() != FALLING || !block.equals(body.blockAt(0.0D, FEET, 0.0D))) {
        return MotionResult.pass(aged.phase() == FALLING ? aged.enter(0, Vec3.ZERO) : aged);
      }
      double lift = Math.max(tuning.scalar("bounce", bounce), -aged.memory().y() * keep);
      return MotionResult.act(aged.enter(0, Vec3.ZERO), new Vec3(velocity.x(), lift, velocity.z()));
    };
  }
}

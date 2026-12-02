package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Unarmed's movement kernels. Pure: they run on the client each tick and on the server to check it. */
public final class UnarmedKernels {
  static final int IDLE = 0;
  static final int PRIMED = 1;
  static final int SLAMMING = 1;
  static final int BLINKING = 1;

  private UnarmedKernels() {
  }

  /**
   * Battering Charge's lunge. {@code prime} pressed while sneaking, or on a key of its own, arms it for {@code window} ticks; an attack while
   * sprinting then commits the sprint as a flat lunge along the look.
   */
  public static MotionAbility lunge(Id prime) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      int window = (int) tuning.scalar("window", 60.0D);
      if (aged.phase() == IDLE) {
        if (input.pressed(prime) && (input.down(VanillaAction.SNEAK) || !input.down(VanillaAction.USE))) {
          return MotionResult.pass(aged.enter(PRIMED, Vec3.ZERO));
        }
        return MotionResult.pass(aged);
      }
      if (aged.phaseTicks() > window) {
        return MotionResult.pass(aged.enter(IDLE, Vec3.ZERO));
      }
      if (!body.sprinting() || !input.pressed(VanillaAction.ATTACK) || aged.cooldownTicks() > 0) {
        return MotionResult.pass(aged);
      }
      Vec3 flat = flat(input.look());
      double speed = tuning.scalar("speed", 0.9D);
      Vec3 velocity = new Vec3(flat.x() * speed, Math.max(body.velocity().y(), 0.1D), flat.z() * speed);
      return MotionResult.act(aged.enter(IDLE, Vec3.ZERO).withCooldown((int) tuning.scalar("cooldown", 20.0D)),
          velocity).withCue(FxCue.of(Id.adapt("unarmed/battering")));
    };
  }

  /** Falling Clap's slam: a sneaking attack while falling drives the player straight down until the ground. */
  public static MotionAbility slam() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (aged.phase() == SLAMMING) {
        if (body.onGround() || body.fluid() != MotionBody.Fluid.NONE) {
          return MotionResult.pass(aged.enter(IDLE, Vec3.ZERO)).withCue(FxCue.of(Id.adapt("unarmed/clap")));
        }
        double speed = tuning.scalar("speed", 1.6D);
        return MotionResult.act(aged, new Vec3(body.velocity().x() * 0.3D, -speed, body.velocity().z() * 0.3D));
      }
      boolean falling = !body.onGround() && body.velocity().y() <= -tuning.scalar("minFall", 0.4D);
      if (!falling || aged.cooldownTicks() > 0 || !input.down(VanillaAction.SNEAK)
          || !input.pressed(VanillaAction.ATTACK)) {
        return MotionResult.pass(aged);
      }
      double speed = tuning.scalar("speed", 1.6D);
      return MotionResult.act(aged.enter(SLAMMING, Vec3.ZERO).withCooldown((int) tuning.scalar("cooldown", 40.0D)),
          new Vec3(0.0D, -speed, 0.0D));
    };
  }

  /**
   * Blink Charge's closing dash. A charge the server grants carries the arrival point in its memory; the kernel spends
   * it and covers the distance over the tuning's {@code ticks} with no velocity of its own.
   */
  public static MotionAbility blink() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      int ticks = Math.max(1, (int) tuning.scalar("ticks", 3.0D));
      if (aged.phase() == BLINKING) {
        int left = ticks - aged.phaseTicks();
        Vec3 remaining = aged.memory().subtract(body.position());
        if (left <= 1) {
          return MotionResult.blink(aged.enter(IDLE, Vec3.ZERO), remaining);
        }
        return MotionResult.blink(aged, remaining.multiply(1.0D / left));
      }
      if (aged.charges() <= 0) {
        return MotionResult.pass(aged);
      }
      Vec3 arrival = aged.memory();
      Vec3 offset = arrival.subtract(body.position());
      return MotionResult.blink(aged.withCharges(0).enter(BLINKING, arrival), offset.multiply(1.0D / ticks))
          .spending(aged.charges()).departedFrom(body.position());
    };
  }

  /**
   * An impulse the server arms by granting a charge: the next tick spends it and pushes the player along the flat
   * look, {@code direction} 1 forward or -1 back, with the tuning's {@code speed} and {@code lift}.
   */
  public static MotionAbility armed(double direction, double defaultLift) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (aged.charges() <= 0) {
        return MotionResult.pass(aged);
      }
      Vec3 flat = flat(input.look());
      double speed = tuning.scalar("speed", 0.75D) * direction;
      double lift = tuning.scalar("lift", defaultLift);
      return MotionResult.act(aged.withCharges(0), new Vec3(flat.x() * speed, lift, flat.z() * speed))
          .spending(aged.charges());
    };
  }

  static Vec3 flat(Vec3 look) {
    Vec3 flat = new Vec3(look.x(), 0.0D, look.z());
    return flat.lengthSquared() < 1.0E-6D ? Vec3.ZERO : flat.normalize();
  }
}

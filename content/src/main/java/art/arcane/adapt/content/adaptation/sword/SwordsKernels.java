package art.arcane.adapt.content.adaptation.sword;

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
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/** Movement kernels of the sword and crafting abilities. Every number can be replaced by a tuning scalar. */
public final class SwordsKernels {
  /** Tuning scalar: 1 limits a kernel to the air. */
  public static final String AIRBORNE = "airborne";
  public static final String SPEED = "speed";
  public static final String LIFT = "lift";
  public static final String TICKS = "ticks";
  public static final String COOLDOWN = "cooldown";
  public static final String VX = "vx";
  public static final String VY = "vy";
  public static final String VZ = "vz";
  /** Tuning scalar: 1 ends a {@link #queued} push of several ticks at a standstill instead of letting it slide on. */
  public static final String STOP = "stop";
  static final int DASHING = 1;

  private SwordsKernels() {
  }

  /**
   * A sprinting attack lunge: while the server keeps one charge armed (a sword in hand), a press of Attack while
   * sprinting adds {@code speed} along the horizontal look and {@code lift} upward to the body's velocity.
   */
  public static MotionAbility lunge(double speed, double lift, int cooldownTicks, @Nullable Id cue) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (!input.pressed(VanillaAction.ATTACK) || aged.charges() < 1 || !body.sprinting() || aged.cooldownTicks() > 0
          || (tuning.scalar(AIRBORNE, 0D) >= 1D && body.onGround())) {
        return MotionResult.pass(aged);
      }
      Vec3 forward = horizontal(input.look());
      double surge = tuning.scalar(SPEED, speed);
      Vec3 velocity = body.velocity().add(forward.x() * surge, tuning.scalar(LIFT, lift), forward.z() * surge);
      int cooldown = (int) Math.round(tuning.scalar(COOLDOWN, cooldownTicks));
      return cued(MotionResult.act(aged.withCooldown(cooldown), velocity), cue);
    };
  }

  /**
   * A straight dash: a press of {@code trigger} drives the body along the look at {@code speed} for {@code ticks}
   * ticks without gravity, then sheds most of that speed. A positive {@code chargeCost} also asks for that many
   * charges, which the server grants when the dash is readied.
   */
  public static MotionAbility dash(Id trigger, double speed, int ticks, int cooldownTicks, int chargeCost,
                                   @Nullable Id cue) {
    Objects.requireNonNull(trigger, "trigger");
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      int length = Math.max(1, (int) Math.round(tuning.scalar(TICKS, ticks)));
      if (aged.phase() == DASHING) {
        if (aged.phaseTicks() < length) {
          return MotionResult.act(aged, aged.memory()).withGravity(0D);
        }
        return MotionResult.act(aged.enter(0, Vec3.ZERO), aged.memory().multiply(0.25D));
      }
      if (!input.pressed(trigger) || aged.cooldownTicks() > 0 || aged.charges() < chargeCost
          || (tuning.scalar(AIRBORNE, 0D) >= 1D && body.onGround())) {
        return MotionResult.pass(aged);
      }
      Vec3 look = input.look();
      Vec3 direction = look.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : look.normalize();
      Vec3 velocity = direction.multiply(tuning.scalar(SPEED, speed));
      int cooldown = (int) Math.round(tuning.scalar(COOLDOWN, cooldownTicks));
      MotionState dashing = aged.withCooldown(cooldown).enter(DASHING, velocity);
      return cued(MotionResult.act(dashing, velocity).withGravity(0D).spending(chargeCost), cue);
    };
  }

  /**
   * A push the server queues: each charge it grants is spent as the velocity in the tuning scalars {@code vx},
   * {@code vy} and {@code vz}, held without gravity for {@code ticks} ticks (default 1). For moves the server decides
   * on and the client plays at once.
   */
  public static MotionAbility queued(@Nullable Id cue) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      int length = Math.max(1, (int) Math.round(tuning.scalar(TICKS, 1D)));
      if (aged.phase() == DASHING) {
        if (aged.phaseTicks() < length) {
          return MotionResult.act(aged, aged.memory()).withGravity(0D);
        }
        MotionState ended = aged.enter(0, Vec3.ZERO);
        return tuning.scalar(STOP, 0D) >= 1D ? MotionResult.act(ended, Vec3.ZERO) : MotionResult.pass(ended);
      }
      if (aged.charges() < 1) {
        return MotionResult.pass(aged);
      }
      Vec3 velocity = new Vec3(tuning.scalar(VX, 0D), tuning.scalar(VY, 0D), tuning.scalar(VZ, 0D));
      MotionResult result = MotionResult.act(length > 1 ? aged.enter(DASHING, velocity) : aged, velocity).spending(1);
      return cued(length > 1 ? result.withGravity(0D) : result, cue);
    };
  }

  /** The horizontal part of {@code look} as a unit vector; +z when it points straight up or down. */
  static Vec3 horizontal(Vec3 look) {
    Vec3 flat = look.withY(0D);
    return flat.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : flat.normalize();
  }

  private static MotionResult cued(MotionResult result, @Nullable Id cue) {
    return cue == null ? result : result.withCue(FxCue.of(cue));
  }
}

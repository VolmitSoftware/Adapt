package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/** Seaborne's movement kernels, run on the client for prediction and on the server for validation. */
public final class SeaborneKernels {
  static final int IDLE = 0;
  static final int JETTING = 1;
  static final int IN_WATER = 1;
  static final int BREACHING = 2;
  private static final double EPSILON = 1.0E-6D;

  private SeaborneKernels() {
  }

  /**
   * Hydro Jet: a press of {@code binding} while swimming spends a charge and drives the player along the look for
   * {@code ticks} ticks at {@code speed}, steering toward the look by {@code steer} each tick. Lava counts at the
   * {@code lava} scale, which is 0 unless Lava Jet lends it. With {@code yield} set, a swimmer in rain leaves the press
   * to Tidecaller.
   */
  public static MotionAbility hydroJet(Id binding, Id cue, Id lavaCue) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      double scale = fluidScale(body, tuning);
      if (aged.phase() == JETTING) {
        int ticks = (int) tuning.scalar("ticks", 8D);
        if (aged.phaseTicks() >= ticks || scale <= 0D) {
          return MotionResult.pass(aged.enter(IDLE, Vec3.ZERO));
        }
        Vec3 heading = steer(aged.memory(), input.look(), tuning.scalar("steer", 0.25D));
        MotionState next = new MotionState(aged.charges(), aged.cooldownTicks(), JETTING, aged.phaseTicks(), heading);
        return MotionResult.act(next, heading.multiply(tuning.scalar("speed", 1.2D) * scale))
            .withGravity(0D)
            .withPose(Pose.SWIMMING);
      }
      boolean swimming = body.fluid() != MotionBody.Fluid.WATER || body.pose() == Pose.SWIMMING;
      if (!input.pressed(binding) || scale <= 0D || !swimming
          || aged.cooldownTicks() > 0 || aged.charges() < 1 || tuning.scalar("yield", 0D) > 0D) {
        return MotionResult.pass(aged);
      }
      Vec3 heading = unit(input.look());
      if (heading == null) {
        return MotionResult.pass(aged);
      }
      MotionState jetting = new MotionState(aged.charges(), (int) tuning.scalar("cooldown", 4D), JETTING, 0,
          heading);
      return MotionResult.act(jetting, heading.multiply(tuning.scalar("speed", 1.2D) * scale))
          .withGravity(0D)
          .withPose(Pose.SWIMMING)
          .spending(1)
          .withCue(FxCue.of(body.fluid() == MotionBody.Fluid.LAVA ? lavaCue : cue));
    };
  }

  /**
   * Tidecaller: a press of {@code binding} in water while {@code water} is set, or anywhere while {@code rain} is set,
   * drives the player along the look in the swim pose for {@code ticks} ticks covering {@code distance} blocks. With
   * {@code yieldSwim} set, a swimmer's press is Hydro Jet's.
   */
  public static MotionAbility tideDash(Id binding, Id cue) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      int ticks = Math.max(1, (int) tuning.scalar("ticks", 6D));
      double speed = tuning.scalar("distance", 8D) / ticks;
      if (aged.phase() == JETTING) {
        if (aged.phaseTicks() >= ticks || body.wallContact(0.6D).isPresent()) {
          return MotionResult.pass(aged.enter(IDLE, Vec3.ZERO));
        }
        return MotionResult.act(aged, aged.memory().multiply(speed)).withGravity(0D).withPose(Pose.SWIMMING);
      }
      boolean wet = body.fluid() == MotionBody.Fluid.WATER && tuning.scalar("water", 1D) > 0D
          || tuning.scalar("rain", 0D) > 0D;
      boolean yields = body.pose() == Pose.SWIMMING && tuning.scalar("yieldSwim", 0D) > 0D;
      if (!input.pressed(binding) || !wet || yields || aged.cooldownTicks() > 0) {
        return MotionResult.pass(aged);
      }
      Vec3 heading = unit(input.look());
      if (heading == null) {
        return MotionResult.pass(aged);
      }
      MotionState dashing = new MotionState(aged.charges(), (int) tuning.scalar("cooldown", 60D), JETTING, 0, heading);
      return MotionResult.act(dashing, heading.multiply(speed))
          .withGravity(0D)
          .withPose(Pose.SWIMMING)
          .withCue(FxCue.of(cue));
    };
  }

  /** Dolphin's Grace kick: a press of {@code binding} while in water gives a short burst along the look. */
  public static MotionAbility dolphinKick(Id binding, Id cue) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (!input.pressed(binding) || body.fluid() != MotionBody.Fluid.WATER || aged.cooldownTicks() > 0) {
        return MotionResult.pass(aged);
      }
      Vec3 heading = unit(input.look());
      if (heading == null) {
        return MotionResult.pass(aged);
      }
      Vec3 velocity = body.velocity().add(heading.multiply(tuning.scalar("kick", 0.6D)));
      return MotionResult.act(aged.withCooldown((int) tuning.scalar("cooldown", 30D)),
              cap(velocity, tuning.scalar("cap", 1.2D)))
          .withCue(FxCue.of(cue));
    };
  }

  /**
   * Dolphin's Grace swim: while the player swims forward in water, less drag and a higher top speed. Each tick adds
   * {@code accel} along the look and caps the speed at {@code cap}.
   */
  public static MotionAbility swim() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (body.fluid() != MotionBody.Fluid.WATER || input.forward() <= 0F
          || (!body.sprinting() && body.pose() != Pose.SWIMMING)) {
        return MotionResult.pass(aged);
      }
      Vec3 heading = unit(input.look());
      if (heading == null) {
        return MotionResult.pass(aged);
      }
      Vec3 velocity = body.velocity().add(heading.multiply(tuning.scalar("accel", 0.03D)));
      return MotionResult.act(aged, cap(velocity, tuning.scalar("cap", 0.6D)));
    };
  }

  /**
   * Breach Leap: rising out of water faster than {@code exit} blocks per tick launches the player to {@code lift} and
   * lightens gravity to {@code gravity} for {@code ticks} ticks.
   */
  public static MotionAbility breachLeap(Id cue) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      boolean inWater = body.fluid() == MotionBody.Fluid.WATER;
      if (aged.phase() == BREACHING) {
        if (aged.phaseTicks() >= (int) tuning.scalar("ticks", 20D) || body.onGround() || inWater) {
          return MotionResult.pass(aged.enter(inWater ? IN_WATER : IDLE, Vec3.ZERO));
        }
        return MotionResult.act(aged, body.velocity()).withGravity(tuning.scalar("gravity", 0.4D));
      }
      if (inWater) {
        return MotionResult.pass(aged.phase() == IN_WATER ? aged : aged.enter(IN_WATER, Vec3.ZERO));
      }
      if (aged.phase() != IN_WATER) {
        return MotionResult.pass(aged);
      }
      Vec3 velocity = body.velocity();
      if (velocity.y() < tuning.scalar("exit", 0.3D) || aged.cooldownTicks() > 0) {
        return MotionResult.pass(aged.enter(IDLE, Vec3.ZERO));
      }
      MotionState breaching = aged.enter(BREACHING, Vec3.ZERO).withCooldown((int) tuning.scalar("cooldown", 40D));
      return MotionResult.act(breaching, velocity.withY(Math.max(velocity.y(), tuning.scalar("lift", 1.0D))))
          .withGravity(tuning.scalar("gravity", 0.4D))
          .withCue(FxCue.of(cue));
    };
  }

  /** The fluid scale Hydro Jet works at: 1 in water, the {@code lava} scalar in lava, 0 out of fluid. */
  static double fluidScale(MotionBody body, MotionTuning tuning) {
    if (body.fluid() == MotionBody.Fluid.WATER) {
      return 1D;
    }
    return body.fluid() == MotionBody.Fluid.LAVA ? Math.max(0D, tuning.scalar("lava", 0D)) : 0D;
  }

  /** {@code heading} bent toward {@code look} by {@code amount}, as a unit vector; the heading when look is empty. */
  static Vec3 steer(Vec3 heading, Vec3 look, double amount) {
    Vec3 target = unit(look);
    if (target == null) {
      return heading;
    }
    Vec3 blended = heading.multiply(1D - amount).add(target.multiply(amount));
    Vec3 result = unit(blended);
    return result == null ? heading : result;
  }

  static Vec3 cap(Vec3 velocity, double max) {
    double length = velocity.length();
    return length <= max || length <= EPSILON ? velocity : velocity.multiply(max / length);
  }

  private static @Nullable Vec3 unit(Vec3 vector) {
    return vector.lengthSquared() <= EPSILON ? null : vector.normalize();
  }
}

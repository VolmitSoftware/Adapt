package art.arcane.adapt.content.motion;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.motion.WallContact;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Objects;
import java.util.Optional;

/**
 * Movement kernels several pairs share. Each is a pure function the Adapt client runs for prediction and the server
 * runs for validation; the server owns charges, cooldowns and protection, and arms a kernel by keeping a charge on it.
 */
public final class MotionKernels {
  public static final int IDLE = 0;
  public static final int ACTIVE = 1;
  /** Highest horizontal speed a wall run or its kick-off reaches, in blocks per tick. */
  public static final double WALL_RUN_CAP = 0.75D;
  private static final double EPSILON = 1.0E-6D;
  private static final double TICKS_PER_SECOND = 20.0D;

  /**
   * Burrow: a press of {@code binding} with a charge starts constant-speed travel along the look, pitch held within
   * {@code maxPitchDegrees}, with no gravity, for at most {@code maxTicks}. A second press or the server seeding the
   * idle phase ends it. When the cell ahead is still closed the body waits in place for the server to open it.
   */
  public record BurrowSpec(Id binding, double blocksPerSecond, double maxPitchDegrees, int maxTicks) {
    public BurrowSpec {
      Objects.requireNonNull(binding, "binding");
      if (!(blocksPerSecond > 0.0D) || !(maxPitchDegrees >= 0.0D) || maxPitchDegrees > 90.0D || maxTicks <= 0) {
        throw new IllegalArgumentException("burrow needs a positive speed, a pitch of 0 to 90 and a positive length");
      }
    }
  }

  /**
   * Wall run: airborne at {@code minSpeed} or faster with a wall within {@code reach} beside the body and not
   * sneaking, one charge starts a run along the wall at {@code gravity} times normal gravity. Speed grows by
   * {@code growth} per second up to {@link #WALL_RUN_CAP}; the run ends after {@code ticks}, on landing, on sneak or
   * when the wall ends. A jump press kicks off diagonally away at {@code kick} times the speed, never past the cap.
   * Glass and barriers are not walls. Charges are the runs left this airtime; the server refills them on landing.
   */
  public static final MotionAbility WALL_RUN = MotionKernels::wallRun;

  /**
   * Use stride: while armed, the Adapt client keeps {@code share} of the movement speed while using an item instead
   * of vanilla's 0.2, and with {@code sprint} above 0 an item use does not drop the sprint. The kernel itself never
   * acts; the client's use slowdown reads its state and tuning.
   */
  public static final MotionAbility USE_STRIDE = MotionKernels::idle;

  /**
   * Attack sprint: while armed, a sprinting attack on the Adapt client keeps the sprint and skips vanilla's 0.6
   * horizontal velocity cut. The kernel never acts; the client's attack reads its state. The server sprint flag is
   * the caller's to restore.
   */
  public static final MotionAbility ATTACK_SPRINT = MotionKernels::idle;

  private MotionKernels() {
  }

  public static MotionAbility burrow(BurrowSpec spec) {
    Objects.requireNonNull(spec, "spec");
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) ->
        burrowStep(spec, body, input, state.aged());
  }

  /** The use speed multiplier the client applies: {@code vanilla} unless the stride is armed with a larger share. */
  public static float strideMultiplier(float vanilla, MotionState state, MotionTuning tuning) {
    if (state.charges() < 1) {
      return vanilla;
    }
    double share = Math.min(1.0D, tuning.scalar("share", 0.0D));
    return share > vanilla ? (float) share : vanilla;
  }

  /** Whether an armed stride keeps the sprint through an item use. */
  public static boolean strideKeepsSprint(MotionState state, MotionTuning tuning) {
    return state.charges() >= 1 && tuning.scalar("sprint", 0.0D) > 0.0D;
  }

  /** Whether an attack sprint kernel in {@code state} keeps the sprint on a hit. */
  public static boolean attackSprintArmed(MotionState state) {
    return state.charges() >= 1;
  }

  private static MotionResult idle(MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) {
    return MotionResult.pass(state.aged());
  }

  private static MotionResult burrowStep(BurrowSpec spec, MotionBody body, MotionInput input, MotionState aged) {
    boolean press = input.pressed(spec.binding());
    if (aged.phase() == ACTIVE) {
      if (press || aged.phaseTicks() >= spec.maxTicks()) {
        return MotionResult.act(aged.enter(IDLE, Vec3.ZERO), Vec3.ZERO);
      }
      return travel(spec, body, input, aged);
    }
    if (!press || aged.charges() < 1 || aged.cooldownTicks() > 0) {
      return MotionResult.pass(aged);
    }
    return travel(spec, body, input, aged.enter(ACTIVE, Vec3.ZERO)).spending(1);
  }

  private static MotionResult travel(BurrowSpec spec, MotionBody body, MotionInput input, MotionState running) {
    Vec3 direction = clampPitch(input.look(), spec.maxPitchDegrees());
    Vec3 step = direction.multiply(spec.blocksPerSecond() / TICKS_PER_SECOND);
    Vec3 velocity = body.collides(step.x(), step.y(), step.z()) ? Vec3.ZERO : step;
    return MotionResult.act(running, velocity).withGravity(0.0D);
  }

  /** {@code look} as a unit vector whose pitch is within {@code maxPitchDegrees} of level. */
  static Vec3 clampPitch(Vec3 look, double maxPitchDegrees) {
    Vec3 flat = new Vec3(look.x(), 0.0D, look.z());
    double horizontal = flat.length();
    if (horizontal < EPSILON) {
      return Vec3.ZERO;
    }
    double limit = Math.toRadians(maxPitchDegrees);
    double pitch = Math.max(-limit, Math.min(limit, Math.atan2(look.y(), horizontal)));
    Vec3 heading = flat.multiply(1.0D / horizontal);
    return heading.multiply(Math.cos(pitch)).withY(Math.sin(pitch));
  }

  private static MotionResult wallRun(MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) {
    MotionState aged = state.aged();
    boolean sneaking = input.down(VanillaAction.SNEAK);
    if (aged.phase() == ACTIVE) {
      return running(body, input, aged, tuning, sneaking);
    }
    if (body.onGround() || sneaking || aged.charges() < 1 || aged.cooldownTicks() > 0) {
      return MotionResult.pass(aged);
    }
    Optional<WallContact> wall = runnableWall(body, tuning);
    if (wall.isEmpty()) {
      return MotionResult.pass(aged);
    }
    Vec3 normal = flat(wall.get().normal()).normalize();
    Vec3 along = tangent(body.velocity(), normal);
    double speed = along.length();
    if (speed < tuning.scalar("minSpeed", 0.25D)) {
      return MotionResult.pass(aged);
    }
    speed = Math.min(WALL_RUN_CAP, speed);
    MotionState run = aged.enter(ACTIVE, normal.multiply(speed));
    return MotionResult.act(run, along.normalize().multiply(speed).withY(0.0D))
        .withGravity(tuning.scalar("gravity", 0.25D)).spending(1);
  }

  private static MotionResult running(MotionBody body, MotionInput input, MotionState aged, MotionTuning tuning,
                                      boolean sneaking) {
    MotionState ended = aged.enter(IDLE, Vec3.ZERO).withCooldown((int) tuning.scalar("cooldown", 4.0D));
    Vec3 memory = aged.memory();
    double speed = memory.length();
    if (body.onGround() || sneaking || speed < EPSILON || aged.phaseTicks() > (int) tuning.scalar("ticks", 30.0D)) {
      return MotionResult.pass(ended);
    }
    Vec3 normal = memory.multiply(1.0D / speed);
    Vec3 along = tangent(body.velocity(), normal);
    if (along.lengthSquared() < EPSILON) {
      return MotionResult.pass(ended);
    }
    Vec3 heading = along.normalize();
    if (input.pressed(VanillaAction.JUMP)) {
      double kickSpeed = Math.min(WALL_RUN_CAP, speed * tuning.scalar("kick", 1.3D));
      Vec3 away = heading.add(normal).normalize().multiply(kickSpeed);
      return MotionResult.act(ended, away.withY(tuning.scalar("kickLift", 0.42D)));
    }
    Optional<WallContact> wall = runnableWall(body, tuning);
    if (wall.isEmpty() || flat(wall.get().normal()).normalize().dot(normal) < 0.9D) {
      return MotionResult.pass(ended);
    }
    double grown = Math.min(WALL_RUN_CAP, speed * (1.0D + tuning.scalar("growth", 0.05D) / TICKS_PER_SECOND));
    double sink = Math.max(body.velocity().y(), -tuning.scalar("maxSink", 0.1D));
    MotionState held = new MotionState(aged.charges(), aged.cooldownTicks(), ACTIVE, aged.phaseTicks(),
        normal.multiply(grown));
    return MotionResult.act(held, heading.multiply(grown).withY(Math.min(0.0D, sink)))
        .withGravity(tuning.scalar("gravity", 0.25D));
  }

  private static Optional<WallContact> runnableWall(MotionBody body, MotionTuning tuning) {
    Optional<WallContact> wall = body.wallContact(tuning.scalar("reach", 0.6D));
    if (wall.isEmpty()) {
      return wall;
    }
    Vec3 normal = flat(wall.get().normal());
    if (normal.lengthSquared() < EPSILON) {
      return Optional.empty();
    }
    Vec3 into = normal.normalize().multiply(-(body.width() / 2.0D + wall.get().distance() + 0.01D));
    String block = body.blockAt(into.x(), body.height() / 2.0D, into.z()).toString();
    if (block.endsWith("glass") || block.endsWith("glass_pane") || block.equals("minecraft:barrier")) {
      return Optional.empty();
    }
    return wall;
  }

  /** The horizontal part of {@code velocity} along the wall whose unit normal is {@code normal}. */
  private static Vec3 tangent(Vec3 velocity, Vec3 normal) {
    Vec3 horizontal = flat(velocity);
    return horizontal.subtract(normal.multiply(horizontal.dot(normal)));
  }

  private static Vec3 flat(Vec3 vector) {
    return new Vec3(vector.x(), 0.0D, vector.z());
  }
}

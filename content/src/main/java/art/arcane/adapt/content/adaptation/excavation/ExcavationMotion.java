package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.ImpulseSpec;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionKernels;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Excavation's predicted movement kernels and the pure orderings its waves use. */
public final class ExcavationMotion {
  public static final Id BURROW_BINDING = Id.adapt("excavation/burrow");
  public static final Id EARTH_MOVER_BINDING = Id.adapt("excavation/earth_mover");
  public static final Id SHAFT_SPRING_BINDING = Id.adapt("excavation/shaft_spring");
  public static final Id ENDER_RISE_BINDING = Id.adapt("excavation/ender_rise");

  public static final Id BURROW_DESCENT = Id.adapt("excavation/burrow_descent");
  public static final Id SHAFT_SPRING = Id.adapt("excavation/shaft_spring");
  public static final Id GROUND_HEAVE = Id.adapt("excavation/ground_heave");
  public static final Id DIGGING_STRIDE = Id.adapt("excavation/digging_stride");
  public static final Id DIVE_BURROW = Id.adapt("excavation/dive_burrow");
  public static final Id ENDER_RISE = Id.adapt("excavation/ender_rise");

  static final double GRAVITY = 0.08D;
  private static final int PHASE_IDLE = 0;
  private static final int PHASE_MOVING = 1;
  private static final int MAX_RIDE_TICKS = 200;

  private ExcavationMotion() {
  }

  /** Rides the shaft floor down at {@code speed} blocks per tick until {@code depth} blocks below the start. */
  public static final MotionAbility BURROW = (MotionBody body, MotionInput input, MotionState state,
                                              MotionTuning tuning) -> ride(body, state, tuning, -1D);

  /** Rises up a dug shaft on the rise binding, the way down undone. */
  public static final MotionAbility RISE = (MotionBody body, MotionInput input, MotionState state,
                                            MotionTuning tuning) -> {
    MotionState aged = state.aged();
    if (aged.phase() == PHASE_IDLE && !input.pressed(ENDER_RISE_BINDING)) {
      return MotionResult.pass(aged);
    }
    return ride(body, state, tuning, 1D);
  };

  /** A jump at a shaft bottom springs the player up {@code height} blocks. */
  public static final MotionAbility SPRING = (MotionBody body, MotionInput input, MotionState state,
                                              MotionTuning tuning) -> {
    MotionState aged = state.aged();
    if (aged.charges() <= 0 || MotionKernels.takeoffRise(body) < 0.0D
        || !(input.pressed(VanillaAction.JUMP) || input.pressed(SHAFT_SPRING_BINDING))) {
      return MotionResult.pass(aged);
    }
    double lift = launchSpeed(tuning.scalar("height", 3D));
    Vec3 velocity = body.velocity().withY(lift);
    return MotionResult.act(aged, velocity).spending(1);
  };

  /** Earth Mover at the player's feet launches them up and along the look. */
  public static final MotionAbility HEAVE = MotionKernels.impulseOnInput(
      new ImpulseSpec(EARTH_MOVER_BINDING, 0.9D, 0.75D, ImpulseSpec.Where.GROUND, 40, 1, null));

  /** A sprint dig keeps the run: one charged burst along the horizontal look. */
  public static final MotionAbility STRIDE = (MotionBody body, MotionInput input, MotionState state,
                                              MotionTuning tuning) -> {
    MotionState aged = state.aged();
    if (aged.charges() <= 0 || !body.sprinting()) {
      return MotionResult.pass(aged);
    }
    Vec3 flat = flat(input.look());
    double speed = tuning.scalar("speed", 0.55D);
    Vec3 velocity = new Vec3(flat.x() * speed, body.velocity().y(), flat.z() * speed);
    return MotionResult.act(aged, velocity).spending(1);
  };

  /** A charged fall keeps falling into the opened shaft and stops dead on its floor. */
  public static final MotionAbility DIVE = (MotionBody body, MotionInput input, MotionState state,
                                            MotionTuning tuning) -> {
    MotionState aged = state.aged();
    if (aged.charges() <= 0) {
      return MotionResult.pass(aged);
    }
    if (!body.onGround()) {
      return MotionResult.pass(aged);
    }
    return MotionResult.act(aged, Vec3.ZERO).spending(1);
  };

  static MotionResult ride(MotionBody body, MotionState state, MotionTuning tuning, double direction) {
    MotionState aged = state.aged();
    double speed = Math.max(0.05D, tuning.scalar("speed", 0.5D));
    if (aged.phase() == PHASE_IDLE) {
      if (aged.charges() <= 0) {
        return MotionResult.pass(aged);
      }
      double depth = Math.max(1D, tuning.scalar("depth", 4D));
      Vec3 goal = body.position().add(0D, depth * direction, 0D);
      MotionState moving = aged.enter(PHASE_MOVING, goal);
      return MotionResult.act(moving, step(body, goal, speed, direction)).withGravity(0D).spending(1);
    }
    Vec3 goal = aged.memory();
    boolean arrived = arrived(body.position().y(), goal.y(), direction);
    if (arrived || aged.phaseTicks() > MAX_RIDE_TICKS) {
      return MotionResult.act(aged.enter(PHASE_IDLE, Vec3.ZERO), Vec3.ZERO);
    }
    return MotionResult.act(aged, step(body, goal, speed, direction)).withGravity(0D);
  }

  /**
   * Whether a ride at {@code y} has reached {@code goalY}. A descent ends one tick of gravity early: the client lifts a
   * zero-gravity velocity by {@link #GRAVITY}, so the last stretch never closes.
   */
  static boolean arrived(double y, double goalY, double direction) {
    return direction < 0D ? y <= goalY + GRAVITY + 0.01D : y >= goalY - 0.01D;
  }

  private static Vec3 step(MotionBody body, Vec3 goal, double speed, double direction) {
    double remaining = Math.abs(goal.y() - body.position().y());
    double move = Math.min(speed, remaining) * direction;
    if (body.collides(0D, move, 0D)) {
      return Vec3.ZERO;
    }
    return new Vec3(0D, move, 0D);
  }

  /** Upward speed that carries a body {@code height} blocks under vanilla gravity. */
  public static double launchSpeed(double height) {
    return Math.sqrt(2D * GRAVITY * Math.max(0D, height)) + 0.05D;
  }

  static Vec3 flat(Vec3 look) {
    double length = Math.sqrt((look.x() * look.x()) + (look.z() * look.z()));
    return length < 1.0E-6D ? Vec3.ZERO : new Vec3(look.x() / length, 0D, look.z() / length);
  }

  /** {dx, dy, dz} offsets ordered nearest first, ties kept in their given order: a ring wave. */
  public static List<int[]> ringOrder(List<int[]> offsets) {
    List<int[]> ordered = new ArrayList<>(offsets);
    ordered.sort(Comparator.comparingInt((int[] offset) ->
        (offset[0] * offset[0]) + (offset[1] * offset[1]) + (offset[2] * offset[2])));
    return ordered;
  }

  /** Ticks a sonar shell moving at {@code blocksPerTick} takes to reach {@code distance}. */
  public static int shellDelay(double distance, double blocksPerTick) {
    if (blocksPerTick <= 0D || distance <= 0D) {
      return 0;
    }
    return (int) Math.min(100L, Math.round(distance / blocksPerTick));
  }
}

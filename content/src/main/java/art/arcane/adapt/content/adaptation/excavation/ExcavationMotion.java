package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionKernels;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.motion.WallContact;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Excavation's predicted movement kernels and the pure orderings its waves use. */
public final class ExcavationMotion {
  public static final Id ENDER_RISE_BINDING = Id.adapt("excavation/ender_rise");

  public static final Id BURROW_DESCENT = Id.adapt("excavation/burrow_descent");
  public static final Id SHAFT_SPRING = Id.adapt("excavation/shaft_spring");
  public static final Id DIGGING_STRIDE = Id.adapt("excavation/digging_stride");
  public static final Id DIVE_BURROW = Id.adapt("excavation/dive_burrow");
  public static final Id ENDER_RISE = Id.adapt("excavation/ender_rise");

  static final double GRAVITY = 0.08D;
  private static final int PHASE_IDLE = 0;
  private static final int PHASE_MOVING = 1;
  private static final int MAX_RIDE_TICKS = 200;
  private static final double SPRINT_SPEED = 0.28D;
  static final int FACE_NONE = 0;
  static final int FACE_HARD = 1;
  static final int FACE_SOFT = 2;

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
        || !input.pressed(VanillaAction.JUMP)) {
      return MotionResult.pass(aged);
    }
    double lift = launchSpeed(tuning.scalar("height", 3D));
    Vec3 velocity = body.velocity().withY(lift);
    return MotionResult.act(aged, velocity).spending(1);
  };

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

  /**
   * Climbs a soft or hard face while jump is held, at {@code softSpeed} or {@code hardSpeed} blocks per second by the
   * face at eye height. With {@code cling} above 0, sneaking holds the body still on the face. With {@code mantle}
   * above 0, a face that ends below eye height lifts the body over its top edge. Whether the face is natural is the
   * server's check.
   */
  public static final MotionAbility CLIMB = (MotionBody body, MotionInput input, MotionState state,
                                             MotionTuning tuning) -> {
    MotionState aged = state.aged();
    if (body.riding() || body.fluid() != MotionBody.Fluid.NONE) {
      return MotionResult.pass(aged);
    }
    Optional<WallContact> wall = body.wallContact(0.3D);
    if (wall.isEmpty()) {
      return MotionResult.pass(aged);
    }
    Vec3 into = wall.get().normal().multiply(-1D);
    double reach = (body.width() / 2D) + wall.get().distance() + 0.1D;
    int feet = face(body.blockAt(into.x() * reach, 0.2D, into.z() * reach));
    int eye = face(body.blockAt(into.x() * reach, body.height() - 0.2D, into.z() * reach));
    if (feet == FACE_NONE && eye == FACE_NONE) {
      return MotionResult.pass(aged);
    }
    if (input.down(VanillaAction.SNEAK) && tuning.scalar("cling", 0D) > 0D) {
      return MotionResult.act(aged, Vec3.ZERO).withGravity(0D);
    }
    if (!input.down(VanillaAction.JUMP)) {
      return MotionResult.pass(aged);
    }
    if (eye == FACE_NONE) {
      if (tuning.scalar("mantle", 0D) <= 0D) {
        return MotionResult.pass(aged);
      }
      return MotionResult.act(aged, new Vec3(into.x() * 0.25D, launchSpeed(1.1D), into.z() * 0.25D));
    }
    double perSecond = eye == FACE_SOFT ? tuning.scalar("softSpeed", 4D) : tuning.scalar("hardSpeed", 3D);
    return MotionResult.act(aged, body.velocity().withY(perSecond / 20D)).withGravity(0D);
  };

  /**
   * Sprints through soft ground, and natural rock when {@code rock} is above 0, as if the server had already cut it:
   * when the sprint step ahead is blocked only by such cells, the body passes them this tick and the server confirms
   * the cut or corrects the body.
   */
  public static final MotionAbility PLOUGH = (MotionBody body, MotionInput input, MotionState state,
                                              MotionTuning tuning) -> {
    MotionState aged = state.aged();
    if (!body.sprinting() || body.riding() || body.fluid() != MotionBody.Fluid.NONE || input.forward() <= 0F) {
      return MotionResult.pass(aged);
    }
    Vec3 flat = flat(input.look());
    if (flat.equals(Vec3.ZERO)) {
      return MotionResult.pass(aged);
    }
    double speed = Math.max(0.05D, tuning.scalar("speed", SPRINT_SPEED));
    if (!body.collides(flat.x() * speed, 0D, flat.z() * speed)) {
      return MotionResult.pass(aged);
    }
    boolean rock = tuning.scalar("rock", 0D) > 0D;
    double reach = (body.width() / 2D) + speed;
    int cells = (int) Math.ceil(body.height());
    for (int cell = 0; cell < cells; cell++) {
      Id type = body.blockAt(flat.x() * reach, cell + 0.5D, flat.z() * reach);
      if (!isAir(type) && !ExcavationSoftFall.isSoftGround(type) && !(rock && ExcavationBlocks.isNaturalRock(type))) {
        return MotionResult.pass(aged);
      }
    }
    return MotionResult.act(aged, new Vec3(flat.x() * speed, body.velocity().y(), flat.z() * speed)).phasing(1);
  };

  /**
   * Spends a charge to carry the body along its flat look for {@code length} blocks at the larger of its own speed
   * and {@code speed}; the carry ends at a wall, in a liquid or over a drop of more than 3 blocks.
   */
  public static final MotionAbility SLIDE_CARRY = (MotionBody body, MotionInput input, MotionState state,
                                                   MotionTuning tuning) -> {
    MotionState aged = state.aged();
    double sprint = Math.max(0.05D, tuning.scalar("speed", SPRINT_SPEED));
    MotionState moving = aged;
    int spend = 0;
    if (aged.phase() == PHASE_IDLE) {
      Vec3 flat = flat(input.look());
      if (aged.charges() <= 0 || flat.equals(Vec3.ZERO)) {
        return MotionResult.pass(aged);
      }
      moving = aged.enter(PHASE_MOVING, flat);
      spend = 1;
    } else if (aged.phaseTicks() * sprint >= tuning.scalar("length", 8D)) {
      return MotionResult.pass(aged.enter(PHASE_IDLE, Vec3.ZERO));
    }
    Vec3 direction = moving.memory();
    Vec3 own = body.velocity();
    double speed = Math.max(sprint, Math.sqrt((own.x() * own.x()) + (own.z() * own.z())));
    if (body.fluid() != MotionBody.Fluid.NONE || body.collides(direction.x() * speed, 0D, direction.z() * speed)
        || (!body.onGround() && body.ledgeBelow(3D) < 0D)) {
      return MotionResult.pass(aged.enter(PHASE_IDLE, Vec3.ZERO));
    }
    return MotionResult.act(moving, new Vec3(direction.x() * speed, own.y(), direction.z() * speed)).spending(spend);
  };

  /**
   * Mole run: with a charge and sneak held, the body moves at {@code speed} blocks per second (sneak speed, 1.3) along
   * the look, pitch held within {@code maxPitch} degrees (45), gravity off. A closed cell ahead holds the body still
   * until the server opens it. Releasing sneak or {@code maxTicks} (1200) ends the run; the server ends it early by
   * seeding the idle phase.
   */
  public static final MotionAbility MOLE = (MotionBody body, MotionInput input, MotionState state,
                                            MotionTuning tuning) -> {
    MotionState aged = state.aged();
    boolean sneaking = input.down(VanillaAction.SNEAK);
    if (aged.phase() == PHASE_MOVING) {
      if (!sneaking || aged.phaseTicks() >= (int) tuning.scalar("maxTicks", 1200D)) {
        return MotionResult.act(aged.enter(PHASE_IDLE, Vec3.ZERO), Vec3.ZERO);
      }
      return MotionResult.act(aged, open(body, mole(input, tuning))).withGravity(0D);
    }
    if (!sneaking || aged.charges() <= 0) {
      return MotionResult.pass(aged);
    }
    return MotionResult.act(aged.enter(PHASE_MOVING, Vec3.ZERO), open(body, mole(input, tuning)))
        .withGravity(0D).spending(1);
  };

  /**
   * Loam passage: a charge starts a ride along the dug path at {@code speed} blocks per second (8), gravity off. The
   * heading is the tuned {@code dx, dy, dz} the server dug along, or the look held between level and {@code maxPitch}
   * degrees up (30) when none is tuned, and is fixed for the ride. It ends after {@code length} blocks, the last
   * admitted block, or at the first closed cell.
   */
  public static final MotionAbility PASSAGE = (MotionBody body, MotionInput input, MotionState state,
                                               MotionTuning tuning) -> {
    MotionState aged = state.aged();
    double perTick = Math.max(0.05D, tuning.scalar("speed", 8D) / 20D);
    MotionState riding = aged;
    int spend = 0;
    if (aged.phase() == PHASE_IDLE) {
      Vec3 heading = passageHeading(input.look(), tuning);
      if (aged.charges() <= 0 || heading.equals(Vec3.ZERO)) {
        return MotionResult.pass(aged);
      }
      riding = aged.enter(PHASE_MOVING, heading);
      spend = 1;
    } else if (aged.phaseTicks() * perTick >= tuning.scalar("length", 8D)) {
      return MotionResult.act(aged.enter(PHASE_IDLE, Vec3.ZERO), Vec3.ZERO);
    }
    Vec3 step = riding.memory().multiply(perTick);
    if (body.collides(step.x(), step.y(), step.z())) {
      return MotionResult.act(riding.enter(PHASE_IDLE, Vec3.ZERO), Vec3.ZERO).spending(spend);
    }
    return MotionResult.act(riding, step).withGravity(0D).spending(spend);
  };

  private static Vec3 mole(MotionInput input, MotionTuning tuning) {
    double limit = Math.max(0D, Math.min(90D, tuning.scalar("maxPitch", 45D)));
    return pitched(input.look(), -limit, limit).multiply(tuning.scalar("speed", 1.3D) / 20D);
  }

  private static Vec3 open(MotionBody body, Vec3 step) {
    return body.collides(step.x(), step.y(), step.z()) ? Vec3.ZERO : step;
  }

  static Vec3 passageHeading(Vec3 look, MotionTuning tuning) {
    Vec3 tuned = new Vec3(tuning.scalar("dx", 0D), tuning.scalar("dy", 0D), tuning.scalar("dz", 0D));
    if (tuned.lengthSquared() > 1.0E-6D) {
      return tuned.normalize();
    }
    double limit = Math.max(0D, Math.min(90D, tuning.scalar("maxPitch", 30D)));
    return pitched(look, 0D, limit);
  }

  /** {@code look} as a unit vector whose pitch is held between {@code minDegrees} and {@code maxDegrees}. */
  static Vec3 pitched(Vec3 look, double minDegrees, double maxDegrees) {
    Vec3 flat = flat(look);
    if (flat.equals(Vec3.ZERO)) {
      return Vec3.ZERO;
    }
    double horizontal = Math.sqrt((look.x() * look.x()) + (look.z() * look.z()));
    double pitch = Math.max(Math.toRadians(minDegrees), Math.min(Math.toRadians(maxDegrees),
        Math.atan2(look.y(), horizontal)));
    return flat.multiply(Math.cos(pitch)).withY(Math.sin(pitch));
  }

  static int face(Id type) {
    if (ExcavationSoftFall.isSoftGround(type)) {
      return FACE_SOFT;
    }
    return ExcavationBlocks.isNaturalRock(type) ? FACE_HARD : FACE_NONE;
  }

  private static boolean isAir(Id type) {
    return type.isMinecraft() && (type.path().equals("air") || type.path().equals("cave_air")
        || type.path().equals("void_air"));
  }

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

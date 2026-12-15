package art.arcane.adapt.content.adaptation.agility.motion;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionKernels;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.motion.WallContact;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Optional;

/** Agility's movement kernels. Each reads only its arguments, so client prediction and server checks agree. */
public final class AgilityKernels {
  public static final int IDLE = 0;
  public static final int LATCHED = 1;
  public static final int SLIDING = 1;
  public static final int CLIMBING = 1;
  public static final int ARMED = 1;
  public static final int SWINGING = 1;
  public static final int SPRINT_AIR = 1;
  public static final int SPRINT_GROUND = 2;
  /** Wall Jump phase for hanging from a piton the server latched; its memory is the hang point. */
  public static final int PITON = 3;

  private static final double EPSILON = 1.0E-6D;
  /** How far ahead of the bounding box a vault finds its obstacle, as the server's fence probe reaches. */
  private static final double VAULT_REACH = 1.2D;
  private static final double VAULT_STEP = 0.3D;

  private AgilityKernels() {
  }

  /**
   * Wall Jump: holding the binding in the air against a wall latches, the latch slides down with friction or runs
   * along the wall at speed, and letting go kicks off along the wall normal blended with the look. Charges are the
   * jumps left this airtime; the server refills them on landing.
   */
  public static MotionAbility wallJump(Id binding) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      return wallStep(binding, body, input, aged, tuning).orElseGet(() -> MotionResult.pass(aged));
    };
  }

  /**
   * Hanging from a piton the server latched: the player holds still with no gravity while the binding is held, and
   * letting go jumps up off it. The hang ends on the ground or after {@code pitonTicks}.
   */
  static MotionResult piton(Id binding, MotionBody body, MotionInput input, MotionState aged, MotionTuning tuning) {
    if (body.onGround() || aged.phaseTicks() > (int) tuning.scalar("pitonTicks", 60.0D)) {
      return MotionResult.pass(aged.enter(IDLE, Vec3.ZERO));
    }
    if (input.down(binding) && !input.released(binding)) {
      return MotionResult.act(aged, Vec3.ZERO).withGravity(0.0D);
    }
    Vec3 jump = flat(input.look()).multiply(tuning.scalar("pitonPush", 0.15D)).withY(tuning.scalar("pitonJump", 0.62D));
    FxCue cue = new FxCue(AgilityMotionIds.CUE_AIR_JUMP, FxArgs.builder().integer("left", aged.charges()).build());
    return MotionResult.act(aged.enter(IDLE, Vec3.ZERO).withCooldown((int) tuning.scalar("cooldown", 4.0D)), jump)
        .withCue(cue);
  }

  static Optional<MotionResult> wallStep(Id binding, MotionBody body, MotionInput input, MotionState aged,
                                         MotionTuning tuning) {
    if (aged.phase() == PITON) {
      return Optional.of(piton(binding, body, input, aged, tuning));
    }
    double reach = tuning.scalar("reach", 0.35D);
    if (body.onGround()) {
      return aged.phase() == LATCHED ? Optional.of(MotionResult.pass(aged.enter(IDLE, Vec3.ZERO))) : Optional.empty();
    }
    boolean holding = input.down(binding) && !input.released(binding);
    if (aged.phase() == LATCHED) {
      Vec3 normal = aged.memory();
      if (!holding) {
        MotionState idle = aged.enter(IDLE, Vec3.ZERO);
        if (aged.charges() < 1 || !input.released(binding)) {
          return Optional.of(MotionResult.pass(idle));
        }
        Vec3 kick = kick(normal, input.look(), tuning);
        FxCue cue = new FxCue(AgilityMotionIds.CUE_WALL_KICK,
            FxArgs.builder().vector("normal", normal).integer("left", aged.charges() - 1).build());
        return Optional.of(MotionResult.act(idle.withCooldown((int) tuning.scalar("cooldown", 4.0D)), kick)
            .spending(1).withCue(cue));
      }
      Optional<WallContact> wall = body.wallContact(reach);
      if (wall.isEmpty()) {
        wall = body.fluidWall(reach);
      }
      if (wall.isEmpty()) {
        return Optional.of(MotionResult.pass(aged.enter(IDLE, Vec3.ZERO)));
      }
      MotionState held = new MotionState(aged.charges(), aged.cooldownTicks(), LATCHED, aged.phaseTicks(),
          wall.get().normal());
      return Optional.of(cling(body.velocity(), wall.get().normal(), held, tuning));
    }
    if (!holding || aged.charges() < 1 || aged.cooldownTicks() > 0) {
      return Optional.empty();
    }
    Optional<WallContact> wall = body.wallContact(reach);
    if (wall.isEmpty()) {
      return Optional.empty();
    }
    Vec3 normal = wall.get().normal();
    Vec3 velocity = body.velocity();
    MotionState latched = aged.enter(LATCHED, normal);
    FxCue cue = new FxCue(AgilityMotionIds.CUE_WALL_LATCH, FxArgs.builder().vector("normal", normal).build());
    return Optional.of(MotionResult.act(latched, velocity.withY(clingFall(velocity.y(), 0.05D))).withCue(cue));
  }

  private static MotionResult cling(Vec3 velocity, Vec3 normal, MotionState held, MotionTuning tuning) {
    Vec3 flatNormal = flat(normal);
    Vec3 flatVelocity = flat(velocity);
    Vec3 along = flatVelocity.subtract(flatNormal.multiply(flatVelocity.dot(flatNormal)));
    double runSpeed = tuning.scalar("runSpeed", 0.22D);
    int runTicks = (int) tuning.scalar("runTicks", 14.0D);
    if (along.length() >= runSpeed && held.phaseTicks() < runTicks) {
      Vec3 run = new Vec3(along.x(), clingFall(velocity.y(), 0.02D), along.z());
      return MotionResult.act(held, run);
    }
    double slide = tuning.scalar("slideSpeed", 0.03D);
    double friction = tuning.scalar("wallFriction", 0.6D);
    Vec3 slid = new Vec3(along.x() * friction, clingFall(velocity.y(), slide), along.z() * friction);
    return MotionResult.act(held, slid);
  }

  /**
   * A latched body's vertical speed: never up, and no faster down than {@code maxFall}. Gravity stays full because the
   * kernel sets this speed again every tick; a reduced gravity would be added back as lift and climb the wall.
   */
  private static double clingFall(double velocityY, double maxFall) {
    return Math.min(0.0D, Math.max(velocityY, -maxFall));
  }

  /** The kick off a wall: out along the normal, blended with where the player looks, plus the jump height. */
  static Vec3 kick(Vec3 normal, Vec3 look, MotionTuning tuning) {
    Vec3 out = flat(normal);
    Vec3 aim = flat(look);
    double blend = tuning.scalar("lookBlend", 0.6D);
    Vec3 direction = out.add(aim.multiply(blend));
    if (direction.lengthSquared() < EPSILON || direction.dot(out) < 0.0D) {
      direction = out;
    }
    direction = direction.lengthSquared() < EPSILON ? Vec3.ZERO : direction.normalize();
    double push = tuning.scalar("kick", 0.38D);
    return new Vec3(direction.x() * push, tuning.scalar("jump", 0.625D), direction.z() * push);
  }

  /**
   * Air Dash: a press of the binding in the air after a sprint jump throws a flat dash along the look. The kernel
   * tracks the sprint jump itself; charges are the dashes left and refill on landing.
   */
  public static MotionAbility airDash(Id binding) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (body.onGround()) {
        int phase = body.sprinting() ? SPRINT_GROUND : IDLE;
        return MotionResult.pass(aged.phase() == phase ? aged : aged.enter(phase, Vec3.ZERO));
      }
      if (aged.phase() == SPRINT_GROUND) {
        aged = aged.enter(SPRINT_AIR, Vec3.ZERO);
      }
      if (aged.phase() != SPRINT_AIR) {
        return MotionResult.pass(aged);
      }
      return dash(binding, input, aged, tuning).orElse(MotionResult.pass(aged));
    };
  }

  static Optional<MotionResult> dash(Id binding, MotionInput input, MotionState aged, MotionTuning tuning) {
    if (!input.pressed(binding) || aged.charges() < 1 || aged.cooldownTicks() > 0) {
      return Optional.empty();
    }
    Vec3 aim = flat(input.look());
    if (aim.lengthSquared() < EPSILON) {
      return Optional.empty();
    }
    aim = aim.normalize();
    double speed = tuning.scalar("speed", 0.85D);
    Vec3 velocity = new Vec3(aim.x() * speed, tuning.scalar("lift", 0.12D), aim.z() * speed);
    FxCue cue = new FxCue(AgilityMotionIds.CUE_DASH,
        FxArgs.builder().vector("direction", aim).integer("left", aged.charges() - 1).build());
    return Optional.of(MotionResult.act(aged.withCooldown((int) tuning.scalar("cooldown", 5.0D)), velocity)
        .spending(1).withCue(cue));
  }

  /**
   * Leap Frog: a jump press while steering a mount that stands on the ground launches the mount up at the tuned
   * {@code launch} velocity. It runs on the steered mount, so the mount leaves on the key press.
   */
  public static MotionAbility mountLeap() {
    return MotionAbility.mounted((MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (!body.riding() || !body.onGround() || !input.pressed(VanillaAction.JUMP) || aged.charges() < 1
          || aged.cooldownTicks() > 0) {
        return MotionResult.pass(aged);
      }
      Vec3 velocity = body.velocity().withY(tuning.scalar("launch", 0.6D));
      return MotionResult.act(aged.withCooldown((int) tuning.scalar("cooldown", 80.0D)), velocity);
    });
  }

  /**
   * Slipstream Slide: a press of the binding while sprinting on the ground drops the player prone and carries them
   * along the look, losing speed by the friction of the floor. The prone pose holds while there is no room to stand.
   */
  public static MotionAbility slide(Id binding) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (aged.phase() == SLIDING) {
        return slideTick(body, aged, tuning);
      }
      if (!input.pressed(binding) || !body.onGround() || !body.sprinting() || aged.cooldownTicks() > 0) {
        return MotionResult.pass(aged);
      }
      Vec3 aim = flat(input.look());
      if (aim.lengthSquared() < EPSILON) {
        return MotionResult.pass(aged);
      }
      Vec3 push = aim.normalize().multiply(tuning.scalar("speed", 0.9D));
      FxCue cue = new FxCue(AgilityMotionIds.CUE_SLIDE, FxArgs.builder().vector("direction", aim.normalize())
          .id("floor", body.blockAt(0.0D, -1.0D, 0.0D)).build());
      return MotionResult.act(aged.enter(SLIDING, push), push.withY(body.velocity().y())).withPose(Pose.SWIMMING)
          .withCue(cue);
    };
  }

  private static MotionResult slideTick(MotionBody body, MotionState aged, MotionTuning tuning) {
    boolean roofed = body.collides(0.0D, 0.6D, 0.0D) || body.collides(0.0D, 1.2D, 0.0D);
    Vec3 carried = aged.memory().multiply(floorFriction(body.blockAt(0.0D, -1.0D, 0.0D), tuning));
    boolean spent = carried.length() < tuning.scalar("minSpeed", 0.12D)
        || aged.phaseTicks() >= (int) tuning.scalar("maxTicks", 24.0D);
    if (spent && !roofed) {
      return MotionResult.pass(aged.enter(IDLE, Vec3.ZERO).withCooldown((int) tuning.scalar("cooldown", 10.0D)));
    }
    if (spent) {
      carried = carried.lengthSquared() < EPSILON ? Vec3.ZERO : carried.normalize().multiply(0.05D);
    }
    MotionState sliding = new MotionState(aged.charges(), aged.cooldownTicks(), SLIDING, aged.phaseTicks(), carried);
    return MotionResult.act(sliding, carried.withY(body.velocity().y())).withPose(Pose.SWIMMING);
  }

  /** How much horizontal speed a slide keeps each tick on {@code floor}. */
  static double floorFriction(Id floor, MotionTuning tuning) {
    String path = floor.path();
    if (path.contains("ice")) {
      return tuning.scalar("iceFriction", 0.985D);
    }
    if (path.contains("sand") || path.contains("gravel") || path.contains("snow") || path.contains("mud")
        || path.contains("soul_soil")) {
      return tuning.scalar("softFriction", 0.8D);
    }
    return tuning.scalar("friction", 0.92D);
  }

  /**
   * Ladder Slide: on a climbable, looking up climbs and looking down descends at once. A descent lifts the climbable's
   * fall cap to the slide speed for the tick, so the body falls by its own physics on both sides; sneaking holds still.
   */
  public static MotionAbility ladderSlide() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (!climbable(body.blockAt(0.0D, 0.0D, 0.0D)) || input.down(VanillaAction.SNEAK)) {
        return MotionResult.pass(aged.phase() == IDLE ? aged : aged.enter(IDLE, Vec3.ZERO));
      }
      double pitch = input.look().y();
      double threshold = tuning.scalar("pitch", 0.5D);
      if (Math.abs(pitch) < threshold) {
        return MotionResult.pass(aged);
      }
      double vertical = pitch > 0.0D ? tuning.scalar("climb", 0.3D) : -tuning.scalar("descend", 0.6D);
      if (vertical == 0.0D) {
        return MotionResult.pass(aged);
      }
      Vec3 velocity = body.velocity().withY(vertical);
      MotionResult result = aged.phase() == CLIMBING
          ? MotionResult.act(aged, velocity)
          : MotionResult.act(aged.enter(CLIMBING, Vec3.ZERO), velocity).withCue(new FxCue(
              AgilityMotionIds.CUE_LADDER_SLIDE, FxArgs.builder().flag("down", pitch < 0.0D)
                  .id("block", body.blockAt(0.0D, 0.0D, 0.0D)).build()));
      return vertical < 0.0D ? result.climbing(-vertical) : result;
    };
  }

  static boolean climbable(Id block) {
    String path = block.path();
    return path.equals("ladder") || path.equals("vine") || path.equals("scaffolding")
        || path.startsWith("twisting_vines") || path.startsWith("weeping_vines") || path.equals("cave_vines")
        || path.equals("cave_vines_plant");
  }

  /**
   * Vault: a press of Jump on the ground with a fence, wall or one-block ledge just ahead clears it in one move,
   * forward and up, with no hop arc for the server to correct.
   */
  public static MotionAbility vault() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      double rise = MotionKernels.takeoffRise(body);
      if (!input.pressed(VanillaAction.JUMP) || rise < 0.0D || aged.cooldownTicks() > 0 || input.forward() <= 0.0F) {
        return MotionResult.pass(aged);
      }
      Vec3 aim = flat(input.look());
      if (aim.lengthSquared() < EPSILON) {
        return MotionResult.pass(aged);
      }
      aim = aim.normalize();
      Vec3 ahead = obstacleAhead(body, aim, tuning.scalar("probe", VAULT_REACH), rise);
      if (ahead == null) {
        return MotionResult.pass(aged);
      }
      double height = obstacleHeight(body, ahead, rise);
      if (height <= 0.0D) {
        return MotionResult.pass(aged);
      }
      double lift = height > 1.2D ? tuning.scalar("fenceLift", 0.62D) : tuning.scalar("ledgeLift", 0.5D);
      double forward = tuning.scalar("forward", 0.32D);
      Vec3 velocity = new Vec3(aim.x() * forward, lift, aim.z() * forward);
      FxCue cue = new FxCue(AgilityMotionIds.CUE_VAULT, FxArgs.builder().number("height", height).vector("direction",
          aim).build());
      return MotionResult.act(aged.withCooldown((int) tuning.scalar("cooldown", 8.0D)), velocity).withCue(cue);
    };
  }

  /**
   * The first offset along {@code aim}, in steps up to {@code reach}, at which the bounding box meets something just
   * above the floor; null when nothing stands that close.
   */
  static Vec3 obstacleAhead(MotionBody body, Vec3 aim, double reach, double rise) {
    for (double step = VAULT_STEP; step <= reach + EPSILON; step += VAULT_STEP) {
      Vec3 ahead = aim.multiply(step);
      if (body.collides(ahead.x(), 0.05D - rise, ahead.z())) {
        return ahead;
      }
    }
    return null;
  }

  /**
   * The height to clear for the obstacle at {@code ahead}, measured from the floor {@code rise} below the feet: 1 for
   * a ledge, 1.5 for a fence or wall, 0 for none.
   */
  static double obstacleHeight(MotionBody body, Vec3 ahead, double rise) {
    if (body.collides(0.0D, 1.6D - rise, 0.0D)) {
      return 0.0D;
    }
    if (!body.collides(ahead.x(), 1.05D - rise, ahead.z())) {
      return 1.0D;
    }
    if (!body.collides(ahead.x(), 1.55D - rise, ahead.z())) {
      return 1.5D;
    }
    return 0.0D;
  }

  /**
   * Kip-Up: the server arms one charge when the player is hit; a press of Jump on the ground inside the window
   * springs up and forward on that tick.
   */
  public static MotionAbility kipUp() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (!input.pressed(VanillaAction.JUMP) || MotionKernels.takeoffRise(body) < 0.0D || aged.charges() < 1
          || aged.cooldownTicks() > 0) {
        return MotionResult.pass(aged);
      }
      Vec3 aim = flat(input.look());
      Vec3 push = aim.lengthSquared() < EPSILON ? Vec3.ZERO : aim.normalize().multiply(tuning.scalar("push", 0.5D));
      Vec3 velocity = new Vec3(push.x(), tuning.scalar("lift", 0.5D), push.z());
      FxCue cue = new FxCue(AgilityMotionIds.CUE_KIP_UP, FxArgs.builder().id("floor",
          body.blockAt(0.0D, -1.0D, 0.0D)).build());
      return MotionResult.act(aged.withCooldown((int) tuning.scalar("cooldown", 10.0D)), velocity).spending(1)
          .withCue(cue);
    };
  }

  /**
   * Roll Landing: holding the binding while falling arms the roll, and the landing keeps the forward momentum of the
   * fall instead of stopping dead. The damage cut stays on the server.
   */
  public static MotionAbility roll(Id binding) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (aged.phase() == ARMED) {
        if (!input.down(binding)) {
          return MotionResult.pass(aged.enter(IDLE, Vec3.ZERO));
        }
        if (!body.onGround()) {
          Vec3 flight = flat(body.velocity());
          Vec3 kept = flight.lengthSquared() > aged.memory().lengthSquared() ? flight : aged.memory();
          return MotionResult.pass(new MotionState(aged.charges(), aged.cooldownTicks(), ARMED, aged.phaseTicks(),
              kept));
        }
        Vec3 carried = aged.memory().multiply(tuning.scalar("keep", 0.9D));
        FxCue cue = new FxCue(AgilityMotionIds.CUE_ROLL, FxArgs.builder().vector("direction", carried)
            .id("floor", body.blockAt(0.0D, -1.0D, 0.0D)).build());
        return MotionResult.act(aged.enter(IDLE, Vec3.ZERO).withCooldown((int) tuning.scalar("cooldown", 6.0D)),
            carried.withY(0.0D)).withCue(cue);
      }
      if (!body.onGround() && input.down(binding) && aged.cooldownTicks() == 0
          && body.velocity().y() < -tuning.scalar("minFall", 0.4D)) {
        return MotionResult.pass(aged.enter(ARMED, flat(body.velocity())));
      }
      return MotionResult.pass(aged);
    };
  }

  /**
   * A sidestep the server arms by giving one charge when it lets a dodge happen: the next tick throws the player
   * sideways, to the side they strafe toward or to the left.
   */
  public static MotionAbility sidestep() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (aged.charges() < 1) {
        return MotionResult.pass(aged);
      }
      Vec3 aim = flat(input.look());
      if (aim.lengthSquared() < EPSILON) {
        aim = new Vec3(0.0D, 0.0D, 1.0D);
      }
      aim = aim.normalize();
      Vec3 left = new Vec3(aim.z(), 0.0D, -aim.x());
      Vec3 side = input.strafe() < 0.0F ? left.multiply(-1.0D) : left;
      double speed = tuning.scalar("speed", 0.24D);
      Vec3 velocity = new Vec3(side.x() * speed, Math.max(body.velocity().y(), tuning.scalar("lift", 0.08D)),
          side.z() * speed);
      FxCue cue = new FxCue(AgilityMotionIds.CUE_DODGE, FxArgs.builder().vector("direction", side).build());
      return MotionResult.act(aged, velocity).spending(aged.charges()).withCue(cue);
    };
  }

  /**
   * A push the server decides, applied by the client so it never snaps back: the server puts the velocity in the
   * tuning as {@code x}, {@code y} and {@code z} (added to the body's own when {@code add} is 1) and arms one charge.
   */
  public static MotionAbility push() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (aged.charges() < 1) {
        return MotionResult.pass(aged);
      }
      Vec3 push = new Vec3(tuning.scalar("x", 0.0D), tuning.scalar("y", 0.0D), tuning.scalar("z", 0.0D));
      if (tuning.scalar("blink", 0.0D) > 0.0D) {
        return MotionResult.blink(aged, push).departedFrom(body.position()).spending(aged.charges());
      }
      Vec3 velocity = tuning.scalar("add", 0.0D) > 0.0D ? body.velocity().add(push) : push;
      int phase = (int) tuning.scalar("phase", 0.0D);
      MotionResult result = MotionResult.act(aged, velocity).spending(aged.charges());
      return phase > 0 ? result.phasing(phase) : result;
    };
  }

  /** Skyrunner's air jump: a press of Jump in the air jumps again and keeps the horizontal momentum. */
  static Optional<MotionResult> airJump(MotionBody body, MotionInput input, MotionState aged,
                                        MotionTuning tuning) {
    if (body.onGround() || !input.pressed(VanillaAction.JUMP) || aged.charges() < 1 || aged.cooldownTicks() > 0) {
      return Optional.empty();
    }
    Vec3 velocity = body.velocity().withY(tuning.scalar("airJump", 0.5D));
    FxCue cue = new FxCue(AgilityMotionIds.CUE_SKY_BEAT, FxArgs.builder().integer("left", aged.charges() - 1)
        .vector("direction", body.velocity().withY(0)).flag("air", true).build());
    return Optional.of(MotionResult.act(aged.withCooldown((int) tuning.scalar("cooldown", 4.0D)), velocity)
        .spending(1).withCue(cue));
  }

  /**
   * Skyrunner: wall jump on its binding, air jump on Jump and dash on Attack, all from one pool of charges the server
   * refills on landing.
   */
  public static MotionAbility skyrunner(Id wallBinding, Id dashBinding) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      Optional<MotionResult> wall = wallStep(wallBinding, body, input, aged, tuning);
      if (wall.isPresent() && (wall.get().acted() || aged.phase() == LATCHED)) {
        return wall.get();
      }
      MotionState free = wall.map(MotionResult::state).orElse(aged);
      if (body.onGround()) {
        return MotionResult.pass(free);
      }
      Optional<MotionResult> jumped = airJump(body, input, free, tuning);
      if (jumped.isPresent()) {
        return jumped.get();
      }
      return dash(dashBinding, input, free, tuning).orElse(MotionResult.pass(free));
    };
  }

  /**
   * Grappling Line: a press of Use with the line in hand throws a line along the look up to {@code range} blocks; when it bites,
   * the player swings around the bite point on a line that only ever shortens, reels in while Jump is held, and lets
   * go with the momentum of the swing when Use is released.
   */
  public static MotionAbility grapple() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (aged.phase() == SWINGING) {
        Vec3 anchor = aged.memory();
        if (!input.down(VanillaAction.USE) || aged.phaseTicks() > (int) tuning.scalar("maxTicks", 200.0D)) {
          FxCue cue = new FxCue(AgilityMotionIds.CUE_GRAPPLE_RELEASE, FxArgs.builder().vector("anchor", anchor).build());
          return MotionResult.act(aged.enter(IDLE, Vec3.ZERO).withCooldown((int) tuning.scalar("cooldown", 20.0D)),
              body.velocity()).withCue(cue);
        }
        return MotionResult.act(aged, swing(body.position().add(0.0D, body.height() * 0.5D, 0.0D), anchor,
            body.velocity(), input.down(VanillaAction.JUMP), tuning));
      }
      if (!input.pressed(VanillaAction.USE) || aged.cooldownTicks() > 0 || aged.charges() < 1) {
        return MotionResult.pass(aged);
      }
      Optional<Vec3> bite = cast(body, input.look(), tuning.scalar("range", 24.0D));
      if (bite.isEmpty()) {
        return MotionResult.pass(aged);
      }
      Vec3 anchor = body.position().add(0.0D, body.height() * 0.5D, 0.0D).add(bite.get());
      FxCue cue = new FxCue(AgilityMotionIds.CUE_GRAPPLE_FIRE, FxArgs.builder().vector("anchor", anchor).build());
      return MotionResult.act(aged.enter(SWINGING, anchor), body.velocity()).spending(1).withCue(cue);
    };
  }

  /** Sweeps the body along {@code look} in half-block steps; the offset of the first step that collides. */
  static Optional<Vec3> cast(MotionBody body, Vec3 look, double range) {
    if (look.lengthSquared() < EPSILON) {
      return Optional.empty();
    }
    Vec3 step = look.normalize();
    for (double travelled = 1.0D; travelled <= range; travelled += 0.5D) {
      Vec3 offset = step.multiply(travelled);
      if (body.collides(offset.x(), offset.y(), offset.z())) {
        return Optional.of(offset);
      }
    }
    return Optional.empty();
  }

  /** One tick of a pendulum on a line that can shorten but never stretch. */
  static Vec3 swing(Vec3 center, Vec3 anchor, Vec3 velocity, boolean reeling, MotionTuning tuning) {
    Vec3 toAnchor = anchor.subtract(center);
    double length = toAnchor.length();
    if (length < EPSILON) {
      return velocity;
    }
    Vec3 inward = toAnchor.multiply(1.0D / length);
    double radial = velocity.dot(inward);
    Vec3 swung = radial < 0.0D ? velocity.subtract(inward.multiply(radial)) : velocity;
    if (reeling) {
      swung = swung.add(inward.multiply(tuning.scalar("reel", 0.12D)));
    }
    double cap = tuning.scalar("maxSpeed", 1.6D);
    return swung.length() > cap ? swung.normalize().multiply(cap) : swung;
  }

  static Vec3 flat(Vec3 vector) {
    return new Vec3(vector.x(), 0.0D, vector.z());
  }
}

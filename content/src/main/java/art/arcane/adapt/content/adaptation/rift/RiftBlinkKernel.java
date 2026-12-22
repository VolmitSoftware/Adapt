package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.api.fx.FxArgs;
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

import java.util.Objects;

/**
 * The predicted Rift Blink: on the trigger, the farthest clear standing spot along the look within reach, reached in one
 * tick by an instant displacement (through walls when the blink phases); the tick after, the carried momentum.
 * Phase 1 holds the carry in {@code memory}.
 */
public final class RiftBlinkKernel implements MotionAbility {
  public static final Id ID = Id.adapt("rift/blink");
  public static final String DISTANCE = "distance";
  public static final String MIN_DISTANCE = "minDistance";
  public static final String CARRY = "carry";
  public static final String SNAP = "snap";
  public static final String COOLDOWN = "cooldown";
  public static final String SPEED_REACH = "speedReach";
  public static final String WATER_REACH = "waterReach";
  /** Share of the body's level velocity at the trigger added to the carry, so a run keeps its live speed. */
  public static final String KEEP = "keep";
  /** Above 0 when the server aims the blink at a spot: {@code TARGET_X/Y/Z}, the feet position in world space. */
  public static final String TARGET = "target";
  public static final String TARGET_X = "targetX";
  public static final String TARGET_Y = "targetY";
  public static final String TARGET_Z = "targetZ";
  /** Above 0 when the blink to the aimed spot also turns the player to {@code TARGET_YAW}, in world degrees. */
  public static final String TARGET_FACE = "targetFace";
  public static final String TARGET_YAW = "targetYaw";
  /** When the blink may pass through blocks: 0 never, 1 always, 2 while sneaking, 3 when not aimed upward. */
  public static final String PHASE = "phase";
  /** Above 0 when lava under the landing counts as ground, so the blink may stop on a lava surface. */
  public static final String LAVA_GROUND = "lavaGround";
  private static final Id LAVA = Id.minecraft("lava");
  private static final double STEP = 0.5D;
  private static final double TARGET_RANGE = 64D;
  private static final double FINE = 0.0625D;
  private static final int CARRYING = 1;

  private final Id trigger;

  public RiftBlinkKernel(Id trigger) {
    this.trigger = Objects.requireNonNull(trigger, "trigger");
  }

  @Override
  public MotionResult step(MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) {
    MotionState aged = state.aged();
    if (aged.phase() == CARRYING) {
      return MotionResult.act(aged.enter(0, Vec3.ZERO), aged.memory());
    }
    if (!input.pressed(trigger) || aged.cooldownTicks() > 0) {
      return MotionResult.pass(aged);
    }
    Vec3 look = input.look();
    if (!Double.isFinite(look.lengthSquared()) || look.lengthSquared() < 1.0E-6D) {
      return MotionResult.pass(aged);
    }
    Vec3 direction = look.normalize();
    double reach = reach(body, tuning);
    boolean phase = phases((int) Math.round(tuning.scalar(PHASE, 0D)), input.down(VanillaAction.SNEAK), direction);
    double minDistance = tuning.scalar(MIN_DISTANCE, 1.5D);
    int snap = (int) Math.round(tuning.scalar(SNAP, 5D));
    boolean lavaGround = tuning.scalar(LAVA_GROUND, 0D) > 0D;
    Vec3 landing = targeted(body, tuning, snap);
    boolean aimed = landing != null;
    if (landing != null) {
      direction = landing.lengthSquared() < 1.0E-6D ? direction : landing.normalize();
    } else {
      landing = phase ? phased(body, direction, reach, minDistance, snap, lavaGround)
          : landing(body, direction, reach, minDistance, snap, lavaGround);
    }
    if (landing == null) {
      return MotionResult.pass(aged);
    }
    Vec3 velocity = body.velocity();
    Vec3 kept = new Vec3(velocity.x(), 0D, velocity.z()).multiply(Math.max(0D, tuning.scalar(KEEP, 0D)));
    Vec3 carry = direction.multiply(Math.max(0D, tuning.scalar(CARRY, 0.35D))).add(kept);
    int cooldown = (int) Math.max(0D, tuning.scalar(COOLDOWN, 40D));
    FxCue cue = new FxCue(RiftCues.BLINK, FxArgs.builder().number("dx", landing.x()).number("dy", landing.y())
        .number("dz", landing.z()).flag("predicted", true).build());
    MotionResult result = MotionResult.blink(aged.withCooldown(cooldown).enter(CARRYING, carry), landing)
        .departedFrom(body.position()).withCue(cue);
    if (aimed && tuning.scalar(TARGET_FACE, 0D) > 0D) {
      result = result.turning((float) tuning.scalar(TARGET_YAW, 0D));
    }
    return phase ? result.phasing(1) : result;
  }

  /**
   * The feet offset of the server's aimed spot when it is set, near enough and clear to stand on, else null. The
   * server picked the spot by its own range, which may pass the blink's reach; it still checks the landing.
   */
  static Vec3 targeted(MotionBody body, MotionTuning tuning, int snap) {
    if (tuning.scalar(TARGET, 0D) <= 0D) {
      return null;
    }
    Vec3 spot = new Vec3(tuning.scalar(TARGET_X, 0D), tuning.scalar(TARGET_Y, 0D), tuning.scalar(TARGET_Z, 0D));
    Vec3 offset = spot.subtract(body.position());
    if (offset.lengthSquared() > TARGET_RANGE * TARGET_RANGE) {
      return null;
    }
    return settle(body, offset, Math.max(0, Math.min(32, snap)), tuning.scalar(LAVA_GROUND, 0D) > 0D);
  }

  static boolean phases(int mode, boolean sneaking, Vec3 direction) {
    return switch (mode) {
      case 1 -> true;
      case 2 -> sneaking;
      case 3 -> direction.y() <= 0.2D;
      default -> false;
    };
  }

  /** The farthest clear standing spot along {@code direction} within reach, walls in between ignored. */
  static Vec3 phased(MotionBody body, Vec3 direction, double reach, double minDistance, int snap, boolean lavaGround) {
    double minimum = Math.max(0.5D, minDistance);
    for (double distance = reach; distance >= minimum; distance -= STEP) {
      Vec3 offset = direction.multiply(distance);
      if (body.collides(offset.x(), offset.y(), offset.z())) {
        continue;
      }
      Vec3 settled = settle(body, offset, Math.max(0, Math.min(32, snap)), lavaGround);
      if (settled != null) {
        return settled;
      }
    }
    return null;
  }

  /** Reach for this tick: longer underwater and longer at a run, as the tuning sets. */
  static double reach(MotionBody body, MotionTuning tuning) {
    double reach = Math.max(0D, tuning.scalar(DISTANCE, 12D));
    if (body.fluid() == MotionBody.Fluid.WATER) {
      reach *= Math.max(1D, tuning.scalar(WATER_REACH, 1D));
    }
    Vec3 velocity = body.velocity();
    double horizontal = Math.sqrt(velocity.x() * velocity.x() + velocity.z() * velocity.z());
    if (horizontal >= 0.15D) {
      reach += Math.max(0D, tuning.scalar(SPEED_REACH, 0D)) * Math.min(1D, horizontal / 0.4D);
    }
    return Math.min(128D, reach);
  }

  /** The feet offset of the farthest clear spot along {@code direction}, or null when none lies past the minimum. */
  static Vec3 landing(MotionBody body, Vec3 direction, double reach, double minDistance, int snap, boolean lavaGround) {
    double clear = 0D;
    for (double distance = STEP; distance <= reach; distance += STEP) {
      Vec3 offset = direction.multiply(distance);
      if (body.collides(offset.x(), offset.y(), offset.z())) {
        break;
      }
      clear = distance;
    }
    double minimum = Math.max(0.5D, minDistance);
    for (double distance = clear; distance >= minimum; distance -= STEP) {
      Vec3 offset = direction.multiply(distance);
      Vec3 settled = settle(body, offset, Math.max(0, Math.min(32, snap)), lavaGround);
      if (settled != null) {
        return settled;
      }
    }
    return null;
  }

  /** The standing spot at or below {@code offset}, found in whole-block drops and then raised onto the floor top. */
  private static Vec3 settle(MotionBody body, Vec3 offset, int snap, boolean lavaGround) {
    for (int drop = 0; drop <= snap; drop++) {
      double y = offset.y() - drop;
      if (body.collides(offset.x(), y, offset.z())) {
        return drop == 0 ? null : floorTop(body, offset, y);
      }
      if (body.collides(offset.x(), y - 0.1D, offset.z())
          || (lavaGround && LAVA.equals(body.blockAt(offset.x(), y - 0.1D, offset.z()))
          && !LAVA.equals(body.blockAt(offset.x(), y, offset.z())))) {
        return new Vec3(offset.x(), y, offset.z());
      }
    }
    return snap == 0 ? offset : null;
  }

  private static Vec3 floorTop(MotionBody body, Vec3 offset, double blocked) {
    for (double y = blocked + FINE; y < blocked + 1D; y += FINE) {
      if (!body.collides(offset.x(), y, offset.z())) {
        return new Vec3(offset.x(), y, offset.z());
      }
    }
    return null;
  }
}

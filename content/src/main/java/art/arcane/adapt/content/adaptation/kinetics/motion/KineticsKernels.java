package art.arcane.adapt.content.adaptation.kinetics.motion;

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
import art.arcane.adapt.platform.value.Vec3;

/** Kinetics' movement kernels. Each reads only its arguments, so client prediction and server checks agree. */
public final class KineticsKernels {
  public static final int IDLE = 0;
  public static final int FLOATING = 1;
  public static final int GLIDING = 1;
  public static final int BRAKING = 2;
  public static final int DIVING = 1;

  private static final int SKATE_SPARK_TICKS = 4;
  private static final double EPSILON = 1.0E-6D;

  private KineticsKernels() {
  }

  /**
   * Moon Jump: a jump on the ground jumps at the full height the level promises on that tick, then
   * falls at reduced gravity until landing or until the float runs out. A {@code holdTicks} tuning longer than the
   * float lets a held sneak stretch it that far.
   */
  public static MotionAbility moonHop() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      double gravity = tuning.scalar("gravity", 0.7D);
      if (aged.phase() == FLOATING) {
        int floatTicks = (int) tuning.scalar("floatTicks", 30.0D);
        int holdTicks = (int) tuning.scalar("holdTicks", 0.0D);
        int limit = holdTicks > floatTicks && input.down(VanillaAction.SNEAK) ? holdTicks : floatTicks;
        if (body.onGround() && aged.phaseTicks() > 1 || aged.phaseTicks() > limit) {
          return MotionResult.pass(aged.enter(IDLE, Vec3.ZERO));
        }
        return MotionResult.pass(aged).withGravity(gravity);
      }
      if (!input.pressed(VanillaAction.JUMP) || MotionKernels.takeoffRise(body) < 0.0D || aged.cooldownTicks() > 0
          || tuning.scalar("sneakOnly", 0.0D) > 0.0D && !input.down(VanillaAction.SNEAK)) {
        return MotionResult.pass(aged);
      }
      Vec3 velocity = body.velocity().withY(tuning.scalar("jump", 0.42D) + tuning.scalar("hop", 0.1D));
      FxCue cue = new FxCue(KineticsMotionIds.CUE_MOON_HOP, FxArgs.builder().number("gravity", gravity).build());
      return MotionResult.act(aged.enter(FLOATING, Vec3.ZERO), velocity).withGravity(gravity).withCue(cue);
    };
  }

  /**
   * Surface Skate: on the ground the player coasts on their momentum when they let go of the movement keys, and
   * sneaking scrubs speed off fast. A {@code hop} tuning turns the speed the first braking tick sheds into lift.
   */
  public static MotionAbility skate() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      Vec3 flat = flat(body.velocity());
      double minSpeed = tuning.scalar("minSpeed", 0.05D);
      if (!body.onGround() || body.fluid() != MotionBody.Fluid.NONE) {
        return MotionResult.pass(aged.phase() == IDLE ? aged : aged.enter(IDLE, Vec3.ZERO));
      }
      if (input.down(VanillaAction.SNEAK)) {
        if (flat.length() < minSpeed) {
          return MotionResult.pass(aged.phase() == IDLE ? aged : aged.enter(IDLE, Vec3.ZERO));
        }
        Vec3 braked = flat.multiply(tuning.scalar("brake", 0.55D));
        MotionState braking = aged.phase() == BRAKING ? aged : aged.enter(BRAKING, Vec3.ZERO);
        double hop = aged.phase() == BRAKING ? 0.0D : Math.min(tuning.scalar("hopMax", 0.0D),
            (flat.length() - braked.length()) * tuning.scalar("hop", 0.0D));
        double rise = hop > 0.0D ? Math.max(0.0D, body.velocity().y()) + hop : body.velocity().y();
        MotionResult result = MotionResult.act(braking, braked.withY(rise));
        return aged.phase() == BRAKING ? result
            : result.withCue(new FxCue(KineticsMotionIds.CUE_SKATE_BRAKE, FxArgs.builder().vector("direction",
                flat).build()));
      }
      boolean steering = Math.abs(input.forward()) > 0.0F || Math.abs(input.strafe()) > 0.0F;
      if (steering) {
        MotionState gliding = new MotionState(aged.charges(), aged.cooldownTicks(), GLIDING,
            aged.phase() == GLIDING ? aged.phaseTicks() : 0, flat);
        return MotionResult.pass(gliding);
      }
      Vec3 carried = aged.memory().multiply(tuning.scalar("glide", 0.96D));
      if (aged.phase() != GLIDING || carried.length() < minSpeed) {
        return MotionResult.pass(aged.phase() == IDLE ? aged : aged.enter(IDLE, Vec3.ZERO));
      }
      MotionState coasting = new MotionState(aged.charges(), aged.cooldownTicks(), GLIDING, aged.phaseTicks(),
          carried);
      MotionResult coast = MotionResult.act(coasting, carried.withY(body.velocity().y()));
      return aged.phaseTicks() % SKATE_SPARK_TICKS != 0 ? coast
          : coast.withCue(new FxCue(KineticsMotionIds.CUE_SKATE, FxArgs.builder().vector("direction", carried).build()));
    };
  }

  /**
   * Mounted Lunge: a charge the server hands over on the rider's spear lunge surges the ridden mount along the rider's
   * heading on the next tick. It runs against the mount, as the rider's client steers it.
   */
  public static MotionAbility mountLunge() {
    return MotionAbility.mounted((MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      Vec3 heading = flat(input.look());
      if (aged.charges() <= 0 || heading.lengthSquared() < EPSILON) {
        return MotionResult.pass(aged);
      }
      Vec3 dash = heading.normalize().multiply(tuning.scalar("speed", 1.0D));
      return MotionResult.act(aged, dash.withY(Math.max(0.1D, body.velocity().y()))).spending(1)
          .withCue(new FxCue(KineticsMotionIds.CUE_MOUNT_SURGE, FxArgs.builder().vector("direction", heading.normalize())
              .build()));
    });
  }

  /**
   * Meteor Cadence: while the server keeps one charge armed (a mace in hand), a fall accelerates smoothly to an exact
   * terminal cap. {@code steerX} and {@code steerZ} add sideways speed each diving tick, held to {@code steerCap}
   * blocks per tick, so a steered dive is predicted on the client too.
   */
  public static MotionAbility meteor() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      double threshold = tuning.scalar("threshold", 0.2D);
      if (body.onGround() || aged.charges() < 1 || body.fluid() != MotionBody.Fluid.NONE
          || body.velocity().y() > -threshold) {
        return MotionResult.pass(aged.phase() == IDLE ? aged : aged.enter(IDLE, Vec3.ZERO));
      }
      double cap = tuning.scalar("cap", 2.4D);
      double falling = Math.max(body.velocity().y() - tuning.scalar("accel", 0.08D), -cap);
      Vec3 velocity = steer(body.velocity(), tuning).withY(falling);
      if (aged.phase() == DIVING) {
        return MotionResult.act(aged, velocity);
      }
      return MotionResult.act(aged.enter(DIVING, Vec3.ZERO), velocity);
    };
  }

  /**
   * Lunge Conductor: while the server keeps one charge armed (a lunge spear in hand), the attack that lunges carries
   * the extra travel on the same tick.
   */
  public static MotionAbility lunge() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (!input.pressed(VanillaAction.ATTACK) || aged.charges() < 1 || aged.cooldownTicks() > 0) {
        return MotionResult.pass(aged);
      }
      Vec3 aim = flat(input.look());
      if (aim.lengthSquared() < EPSILON) {
        return MotionResult.pass(aged);
      }
      Vec3 extra = aim.normalize().multiply(tuning.scalar("extra", 0.4D));
      Vec3 velocity = body.velocity().add(extra.x(), tuning.scalar("lift", 0.05D), extra.z());
      FxCue cue = new FxCue(KineticsMotionIds.CUE_LUNGE, FxArgs.builder().vector("direction", aim.normalize()).build());
      return MotionResult.act(aged.withCooldown((int) tuning.scalar("cooldown", 10.0D)), velocity).withCue(cue);
    };
  }

  /**
   * Charge Lance: while the server keeps one charge armed (a spear in hand), each attack reports the speed the
   * client moved at, leaving the velocity as it was. The server checks it against its own envelope.
   */
  public static MotionAbility chargeReport() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (!input.pressed(VanillaAction.ATTACK) || aged.charges() < 1) {
        return MotionResult.pass(aged);
      }
      return MotionResult.act(aged, body.velocity());
    };
  }

  private static Vec3 steer(Vec3 velocity, MotionTuning tuning) {
    double steerX = tuning.scalar("steerX", 0.0D);
    double steerZ = tuning.scalar("steerZ", 0.0D);
    if (steerX == 0.0D && steerZ == 0.0D) {
      return velocity;
    }
    double x = velocity.x() + steerX;
    double z = velocity.z() + steerZ;
    double cap = Math.max(0.0D, tuning.scalar("steerCap", 0.6D));
    double speed = Math.sqrt((x * x) + (z * z));
    if (speed > cap && speed > EPSILON) {
      x *= cap / speed;
      z *= cap / speed;
    }
    return new Vec3(x, velocity.y(), z);
  }

  static Vec3 flat(Vec3 vector) {
    return new Vec3(vector.x(), 0.0D, vector.z());
  }
}

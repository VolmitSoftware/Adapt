package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionKernels;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Blocking's movement kernels. Kernels fired by a server event (a parry, a blocked hit) wait for a charge the server
 * grants through {@code MotionPort.charge} and spend it on the next tick.
 */
public final class GuardKernels {
  static final int IDLE = 0;
  static final int ARMED = 1;
  static final int LUNGING = 2;
  static final int CHARGE_GAP = 10;
  static final int AIRBORNE_TICKS = 2;

  private GuardKernels() {
  }

  /**
   * Bulwark Bash: an attack in a sprint-jump arms the lunge, and the landing frame pushes the body along the remembered
   * heading for {@code ticks} ticks, fading out.
   */
  public static MotionAbility bashLunge() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      double speed = tuning.scalar("speed", 0.85D);
      int ticks = (int) tuning.scalar("ticks", 4.0D);
      if (aged.phase() == IDLE) {
        if (aged.cooldownTicks() == 0 && !body.onGround() && body.sprinting() && input.pressed(VanillaAction.ATTACK)) {
          return MotionResult.pass(aged.enter(ARMED, flat(input.look())));
        }
        return MotionResult.pass(aged);
      }
      if (aged.phase() == ARMED) {
        if (!body.onGround()) {
          return MotionResult.pass(aged.phaseTicks() > 40 ? aged.enter(IDLE, Vec3.ZERO) : aged);
        }
        MotionState lunging = aged.enter(LUNGING, aged.memory()).withCooldown((int) tuning.scalar("cooldown", 20.0D));
        return MotionResult.act(lunging, push(body, aged.memory(), speed))
            .withCue(FxCue.of(BlockingDeclarations.CUE_BASH));
      }
      if (aged.phaseTicks() >= ticks) {
        return MotionResult.pass(aged.enter(IDLE, Vec3.ZERO));
      }
      double fade = 1.0D - ((double) aged.phaseTicks() / ticks);
      return MotionResult.act(aged, push(body, aged.memory(), speed * fade));
    };
  }

  /**
   * Multi-Armor: a jump pressed after {@code AIRBORNE_TICKS} ticks off the floor, out of water and lava, reports to the
   * server, which unfolds the wings on that frame. The takeoff of a jump and the first ticks after stepping off a
   * ledge do not count. The velocity is left as it was.
   */
  public static MotionAbility wingJump() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (MotionKernels.takeoffRise(body) >= 0.0D || body.fluid() != MotionBody.Fluid.NONE) {
        return MotionResult.pass(aged.phase() == IDLE ? aged : aged.enter(IDLE, Vec3.ZERO));
      }
      MotionState airborne = aged.phase() == ARMED ? aged : aged.enter(ARMED, Vec3.ZERO);
      if (airborne.cooldownTicks() > 0 || airborne.phaseTicks() < AIRBORNE_TICKS
          || !input.pressed(VanillaAction.JUMP)) {
        return MotionResult.pass(airborne);
      }
      return MotionResult.act(airborne.withCooldown(CHARGE_GAP), body.velocity());
    };
  }

  /** Parry Fade: a granted charge slips the body sideways, toward the strafe key or to the right. */
  public static MotionAbility slip() {
    return charged((MotionBody body, MotionInput input, MotionTuning tuning) -> {
      Vec3 forward = flat(input.look());
      double side = input.strafe() > 0.0F ? 1.0D : -1.0D;
      Vec3 left = new Vec3(forward.z(), 0.0D, -forward.x());
      return left.multiply(side * tuning.scalar("speed", 0.7D)).withY(Math.max(body.velocity().y(), 0.1D));
    });
  }

  /** Rift Parry: a granted charge throws the body forward and up toward the shooter it is about to stand beside. */
  public static MotionAbility blink() {
    return charged((MotionBody body, MotionInput input, MotionTuning tuning) ->
        flat(input.look()).multiply(tuning.scalar("speed", 1.2D)).withY(tuning.scalar("lift", 0.35D)));
  }

  /** Rush to Cover: a granted charge dashes the body along its heading toward the ally it faces. */
  public static MotionAbility dash() {
    return charged((MotionBody body, MotionInput input, MotionTuning tuning) ->
        flat(input.look()).multiply(tuning.scalar("speed", 1.1D)).withY(tuning.scalar("lift", 0.15D)));
  }

  /** Shield Hop: a granted charge springs the body back from the hit it just blocked. */
  public static MotionAbility springBack() {
    return charged((MotionBody body, MotionInput input, MotionTuning tuning) ->
        flat(input.look()).multiply(-tuning.scalar("speed", 0.6D)).withY(tuning.scalar("lift", 0.3D)));
  }

  /**
   * Guarded Stride: while the shield is up on the ground, the walk keeps full speed and steps up one block when the
   * way ahead is blocked at the feet and free above.
   */
  public static MotionAbility stride() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (!input.down(VanillaAction.USE) || !body.onGround() || (input.forward() == 0.0F && input.strafe() == 0.0F)) {
        return MotionResult.pass(aged);
      }
      Vec3 forward = flat(input.look());
      Vec3 left = new Vec3(forward.z(), 0.0D, -forward.x());
      Vec3 heading = forward.multiply(input.forward()).add(left.multiply(input.strafe()));
      if (heading.lengthSquared() < 1.0E-6D) {
        return MotionResult.pass(aged);
      }
      Vec3 walk = heading.normalize().multiply(tuning.scalar("speed", 0.215D));
      double up = body.velocity().y();
      Vec3 probe = heading.normalize().multiply(0.6D);
      if (body.collides(probe.x(), 0.0D, probe.z()) && !body.collides(probe.x(), 1.05D, probe.z())) {
        up = tuning.scalar("step", 0.42D);
      }
      return MotionResult.act(aged, walk.withY(up));
    };
  }

  /** The horizontal unit heading of a look vector; straight ahead along +Z when the look is vertical. */
  public static Vec3 flat(Vec3 look) {
    Vec3 level = look.withY(0.0D);
    return level.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : level.normalize();
  }

  private static Vec3 push(MotionBody body, Vec3 heading, double speed) {
    return heading.multiply(speed).withY(body.velocity().y());
  }

  private static MotionAbility charged(Impulse impulse) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (aged.charges() <= 0 || aged.cooldownTicks() > 0) {
        return MotionResult.pass(aged);
      }
      return MotionResult.act(aged.withCooldown(CHARGE_GAP), impulse.velocity(body, input, tuning)).spending(1);
    };
  }

  @FunctionalInterface
  private interface Impulse {
    Vec3 velocity(MotionBody body, MotionInput input, MotionTuning tuning);
  }
}

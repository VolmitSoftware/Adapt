package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.adaptation.blocking.GuardKernels;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Taming's movement kernels. The ridden ones step the mount's body under the rider's input, so the client moves the
 * vehicle on the frame of the press and the server checks the same function.
 */
public final class MountKernels {
  static final int IDLE = 0;
  static final int CHARGING = 1;

  private MountKernels() {
  }

  /**
   * Mounted Tactics: the charge key on the ground drives the mount forward for {@code ticks}; in lava the mount keeps
   * its lava speed; a jump press on the ground adds the {@code jump} bonus.
   */
  public static MotionAbility mount(Id charge) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      Vec3 forward = GuardKernels.flat(input.look());
      if (aged.phase() == CHARGING) {
        if (aged.phaseTicks() >= (int) tuning.scalar("ticks", 12.0D)) {
          return MotionResult.pass(aged.enter(IDLE, Vec3.ZERO));
        }
        return MotionResult.act(aged, aged.memory().multiply(tuning.scalar("charge", 0.6D)).withY(body.velocity().y()));
      }
      if (input.pressed(charge) && body.onGround() && input.forward() > 0.0F && aged.cooldownTicks() == 0) {
        MotionState charging = aged.enter(CHARGING, forward).withCooldown((int) tuning.scalar("cooldown", 60.0D));
        return MotionResult.act(charging, forward.multiply(tuning.scalar("charge", 0.6D)).withY(body.velocity().y()))
            .withCue(FxCue.of(TamingDeclarations.CUE_CHARGE));
      }
      if (body.fluid() == MotionBody.Fluid.LAVA && input.forward() > 0.0F) {
        return MotionResult.act(aged, forward.multiply(tuning.scalar("lava", 0.3D)).withY(body.velocity().y()));
      }
      double jump = tuning.scalar("jump", 0.0D);
      if (jump > 0.0D && body.onGround() && input.pressed(VanillaAction.JUMP)) {
        return MotionResult.act(aged, body.velocity().withY(jump));
      }
      return MotionResult.pass(aged);
    };
  }

  /** Iron Steed: the ridden golem walks along the rider's heading, back and sideways with the strafe keys, and hops on Jump. */
  public static MotionAbility steed() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      double up = body.velocity().y();
      if (body.onGround() && input.pressed(VanillaAction.JUMP)) {
        up = tuning.scalar("hop", 0.42D);
      }
      double ahead = input.forward();
      double aside = input.strafe();
      if (ahead == 0.0D && aside == 0.0D) {
        return up == body.velocity().y() ? MotionResult.pass(aged) : MotionResult.act(aged, body.velocity().withY(up));
      }
      Vec3 heading = GuardKernels.flat(input.look());
      Vec3 left = new Vec3(heading.z(), 0.0D, -heading.x());
      Vec3 wish = heading.multiply(ahead).add(left.multiply(aside));
      double length = Math.sqrt(wish.lengthSquared());
      Vec3 walk = wish.multiply(tuning.scalar("speed", 0.18D) * Math.min(1.0D, length) / length);
      return MotionResult.act(aged, walk.withY(up));
    };
  }

  /** Sea Legs: a mount in water swims along the rider's heading and floats up to the surface instead of sinking. */
  public static MotionAbility seaLegs() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (body.fluid() != MotionBody.Fluid.WATER) {
        return MotionResult.pass(aged);
      }
      double rise = Math.min(tuning.scalar("buoyancy", 0.06D), Math.max(body.velocity().y() + 0.02D, 0.0D));
      Vec3 swim = input.forward() > 0.0F
          ? GuardKernels.flat(input.look()).multiply(tuning.scalar("speed", 0.12D) * input.forward())
          : body.velocity().withY(0.0D);
      return MotionResult.act(aged, swim.withY(rise));
    };
  }

  /**
   * Scout Mount: a ridden mount on the ground with forward held runs at no less than the {@code pace} the server gives
   * from the rider's Trailblazer reward. Bodies no wider than {@code minWidth} are the rider itself, left alone.
   */
  public static MotionAbility scout() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      double pace = tuning.scalar("pace", 0.0D) * input.forward();
      if (pace <= 0.0D || !body.onGround() || body.width() <= tuning.scalar("minWidth", 0.8D)) {
        return MotionResult.pass(aged);
      }
      Vec3 velocity = body.velocity();
      if ((velocity.x() * velocity.x()) + (velocity.z() * velocity.z()) >= pace * pace) {
        return MotionResult.pass(aged);
      }
      return MotionResult.act(aged, GuardKernels.flat(input.look()).multiply(pace).withY(velocity.y()));
    };
  }

}

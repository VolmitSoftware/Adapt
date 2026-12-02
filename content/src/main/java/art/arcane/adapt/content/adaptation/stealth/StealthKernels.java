package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Stealth's movement kernels. Pure: they run on the client each tick and on the server to check it. */
public final class StealthKernels {
  static final int IDLE = 0;
  static final int RECENT_SPRINT = 1;
  static final int GLIDING = 2;
  private static final double STEP_LIFT = 0.42D;
  private static final double STEP_DROP = -0.5D;
  private static final int STEP_COOLDOWN = 4;

  private StealthKernels() {
  }

  /**
   * Silent stepping while sneaking: walking into a one-block rise lifts the player onto it, and walking off a
   * one-block ledge carries them down it. A deeper drop is left to the vanilla sneak edge guard.
   */
  public static MotionAbility sneakStep() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      Vec3 wish = wish(input);
      if (!input.down(VanillaAction.SNEAK) || !body.onGround() || wish.lengthSquared() < 1.0E-6D
          || aged.cooldownTicks() > 0) {
        return MotionResult.pass(aged);
      }
      double probe = tuning.scalar("probe", 0.45D);
      double push = tuning.scalar("push", 0.36D);
      double px = wish.x() * probe;
      double pz = wish.z() * probe;
      if (tuning.scalar("stepUp", 1.0D) > 0.0D && body.collides(px, 0.0D, pz) && !body.collides(px, 1.01D, pz)
          && !body.collides(0.0D, 1.01D, 0.0D)) {
        return step(aged, new Vec3(wish.x() * push, STEP_LIFT, wish.z() * push));
      }
      if (tuning.scalar("stepDown", 1.0D) > 0.0D && !body.collides(px, -0.1D, pz) && !body.collides(px, -1.0D, pz)
          && body.collides(px, -1.1D, pz)) {
        return step(aged, new Vec3(wish.x() * push, STEP_DROP, wish.z() * push));
      }
      return MotionResult.pass(aged);
    };
  }

  /**
   * Low Glide: crouching within a few ticks of a sprint drops the player prone and slides them on the sprint's
   * momentum, a {@code share} of it, slowing by {@code friction} each tick until it fades or sneak is let go.
   */
  public static MotionAbility lowGlide() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (aged.phase() == GLIDING) {
        Vec3 slide = aged.memory().multiply(Math.pow(tuning.scalar("friction", 0.9D), aged.phaseTicks()));
        if (!input.down(VanillaAction.SNEAK) || slide.lengthSquared() < 0.0025D) {
          return MotionResult.pass(aged.enter(IDLE, Vec3.ZERO));
        }
        return MotionResult.act(aged, new Vec3(slide.x(), body.velocity().y(), slide.z())).withPose(Pose.SWIMMING);
      }
      if (body.sprinting() && body.onGround()) {
        Vec3 velocity = body.velocity();
        return MotionResult.pass(aged.enter(RECENT_SPRINT, new Vec3(velocity.x(), 0.0D, velocity.z())));
      }
      if (aged.phase() == RECENT_SPRINT && aged.phaseTicks() > (int) tuning.scalar("window", 6.0D)) {
        return MotionResult.pass(aged.enter(IDLE, Vec3.ZERO));
      }
      if (aged.phase() != RECENT_SPRINT || !input.pressed(VanillaAction.SNEAK) || !body.onGround()) {
        return MotionResult.pass(aged);
      }
      Vec3 start = aged.memory().multiply(tuning.scalar("share", 0.75D));
      return MotionResult.act(aged.enter(GLIDING, start), new Vec3(start.x(), body.velocity().y(), start.z()))
          .withPose(Pose.SWIMMING).withCue(FxCue.of(Id.adapt("stealth/low_glide")));
    };
  }

  /**
   * A blink the server arms with a charge and a world target in memory: the next tick moves the body onto that target
   * at once, keeping its velocity.
   */
  public static MotionAbility blink() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (aged.charges() <= 0) {
        return MotionResult.pass(aged);
      }
      Vec3 offset = aged.memory().subtract(body.position());
      return MotionResult.blink(aged.withCharges(0), offset).spending(aged.charges());
    };
  }

  private static MotionResult step(MotionState state, Vec3 velocity) {
    return MotionResult.act(state.withCooldown(STEP_COOLDOWN), velocity);
  }

  /** The flat direction the movement keys point relative to the look; zero with no key held. */
  static Vec3 wish(MotionInput input) {
    Vec3 look = input.look();
    Vec3 forward = new Vec3(look.x(), 0.0D, look.z());
    if (forward.lengthSquared() < 1.0E-6D) {
      return Vec3.ZERO;
    }
    forward = forward.normalize();
    Vec3 left = new Vec3(forward.z(), 0.0D, -forward.x());
    Vec3 wish = forward.multiply(input.forward()).add(left.multiply(input.strafe()));
    return wish.lengthSquared() < 1.0E-6D ? Vec3.ZERO : wish.normalize();
  }
}

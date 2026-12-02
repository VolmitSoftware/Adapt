package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Golem Springboard on the client: a charge the server grants while the owner falls onto their golem bounces the
 * body up at {@code bounce}, keeping {@code carry} of its horizontal speed, as a slime block would.
 */
public final class SpringboardKernel implements MotionAbility {
  @Override
  public MotionResult step(MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) {
    MotionState aged = state.aged();
    if (aged.charges() < 1 || aged.cooldownTicks() > 0) {
      return MotionResult.pass(aged);
    }
    Vec3 velocity = body.velocity();
    if (velocity.y() >= 0.0D && !body.onGround()) {
      return MotionResult.pass(aged);
    }
    double carry = Math.max(0.0D, Math.min(1.0D, tuning.scalar("carry", 0.8D)));
    double bounce = Math.max(tuning.scalar("bounce", 0.9D), -velocity.y() * tuning.scalar("restitution", 0.0D));
    Vec3 launch = new Vec3(velocity.x() * carry, bounce, velocity.z() * carry);
    return MotionResult.act(aged.withCooldown((int) tuning.scalar("cooldownTicks", 10.0D)), launch).spending(1);
  }
}

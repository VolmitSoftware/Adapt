package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Calculated Fall on the client: with a charge, a body falling faster than {@code minFallSpeed} within
 * {@code reach} blocks of the floor is slowed to {@code touchdownSpeed}, so it lands standing.
 */
public final class CalculatedFallKernel implements MotionAbility {
  @Override
  public MotionResult step(MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) {
    MotionState aged = state.aged();
    if (aged.charges() < 1 || aged.cooldownTicks() > 0 || body.onGround() || body.fluid() != MotionBody.Fluid.NONE) {
      return MotionResult.pass(aged);
    }
    Vec3 velocity = body.velocity();
    if (velocity.y() > -tuning.scalar("minFallSpeed", 0.9D)) {
      return MotionResult.pass(aged);
    }
    double drop = body.ledgeBelow(tuning.scalar("reach", 1.5D));
    if (drop < 0.0D) {
      return MotionResult.pass(aged);
    }
    Vec3 soft = new Vec3(velocity.x(), -Math.abs(tuning.scalar("touchdownSpeed", 0.1D)), velocity.z());
    return MotionResult.act(aged.withCooldown((int) tuning.scalar("cooldownTicks", 20.0D)), soft).spending(1);
  }
}

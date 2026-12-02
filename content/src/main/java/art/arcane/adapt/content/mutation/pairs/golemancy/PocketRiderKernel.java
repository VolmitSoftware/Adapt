package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Pocket Rider on the client: the ridden copper golem walks where the shrunk rider looks at {@code speed} and hops on
 * the rider key; with no input the kernel passes and the golem keeps its work path.
 */
public final class PocketRiderKernel implements MotionAbility {
  private final Id hop;

  public PocketRiderKernel(Id hop) {
    this.hop = hop;
  }

  @Override
  public MotionResult step(MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) {
    MotionState aged = state.aged();
    double up = body.velocity().y();
    if (body.onGround() && input.pressed(hop)) {
      up = tuning.scalar("hop", 0.42D);
    }
    if (input.forward() <= 0.0F) {
      return up == body.velocity().y() ? MotionResult.pass(aged) : MotionResult.act(aged, body.velocity().withY(up));
    }
    Vec3 look = input.look().withY(0.0D);
    if (look.lengthSquared() < 1.0E-6D) {
      return MotionResult.pass(aged);
    }
    Vec3 walk = look.normalize().multiply(tuning.scalar("speed", 0.2D) * input.forward());
    return MotionResult.act(aged, walk.withY(up));
  }
}

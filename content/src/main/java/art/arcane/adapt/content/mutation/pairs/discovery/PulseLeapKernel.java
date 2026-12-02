package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Pulse Leap on the client: a charge the server grants launches the body along the tuned bearing ({@code dirX},
 * {@code dirZ}) at {@code speed} with {@code lift}, then hangs with gravity cut by {@code gravityCut} until landing.
 */
public final class PulseLeapKernel implements MotionAbility {
  public static final int HANG = 1;
  private static final int LANDING_GRACE_TICKS = 3;

  @Override
  public MotionResult step(MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) {
    MotionState aged = state.aged();
    double gravity = 1.0D - Math.max(0.0D, Math.min(1.0D, tuning.scalar("gravityCut", 0.6D)));
    if (aged.phase() == HANG) {
      int maxHang = (int) tuning.scalar("maxHangTicks", 200.0D);
      if ((body.onGround() && aged.phaseTicks() > LANDING_GRACE_TICKS) || aged.phaseTicks() > maxHang) {
        return MotionResult.pass(aged.enter(0, Vec3.ZERO));
      }
      return MotionResult.pass(aged).withGravity(gravity);
    }
    if (aged.charges() < 1) {
      return MotionResult.pass(aged);
    }
    double dx = tuning.scalar("dirX", 0.0D);
    double dz = tuning.scalar("dirZ", 0.0D);
    double length = Math.sqrt(dx * dx + dz * dz);
    if (length < 1.0E-4D) {
      return MotionResult.pass(aged);
    }
    double speed = tuning.scalar("speed", 1.0D);
    Vec3 launch = new Vec3(dx / length * speed, tuning.scalar("lift", 0.6D), dz / length * speed);
    return MotionResult.act(aged.enter(HANG, launch), launch).spending(1).withGravity(gravity);
  }
}

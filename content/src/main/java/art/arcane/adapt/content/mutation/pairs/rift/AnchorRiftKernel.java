package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.fx.FxCue;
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
 * Anchor Rift on the client: with a charge the server armed (levitating with a mace in hand), the descent press in the
 * air starts a dive at once, and every tick until landing the fall gains {@link #ACCEL} with gravity scaled by
 * {@link #GRAVITY}, up to {@link #TERMINAL}. The server can also start the dive with {@code MotionPort.enter}.
 */
public final class AnchorRiftKernel implements MotionAbility {
  public static final Id ID = Id.adapt("rift/anchor_rift");
  public static final Id CUE = Id.adapt("rift/anchor_rift_dive");
  public static final String ACCEL = "accel";
  public static final String TERMINAL = "terminal";
  public static final String GRAVITY = "gravity";
  public static final int DIVING = 1;

  private final Id trigger;

  public AnchorRiftKernel(Id trigger) {
    this.trigger = Objects.requireNonNull(trigger, "trigger");
  }

  @Override
  public MotionResult step(MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) {
    MotionState aged = state.aged();
    boolean grounded = body.onGround() || body.fluid() != MotionBody.Fluid.NONE;
    if (aged.phase() == DIVING) {
      if (grounded) {
        return MotionResult.pass(aged.enter(0, Vec3.ZERO));
      }
      return MotionResult.act(aged, pulled(body, tuning)).withGravity(gravity(tuning));
    }
    if (grounded || aged.charges() < 1 || !input.pressed(trigger)) {
      return MotionResult.pass(aged);
    }
    MotionState diving = aged.withCharges(aged.charges() - 1).enter(DIVING, Vec3.ZERO);
    return MotionResult.act(diving, pulled(body, tuning)).withGravity(gravity(tuning)).spending(1)
        .withCue(FxCue.of(CUE));
  }

  private static Vec3 pulled(MotionBody body, MotionTuning tuning) {
    Vec3 velocity = body.velocity();
    double terminal = Math.max(0.1D, tuning.scalar(TERMINAL, 3.5D));
    double falling = Math.min(velocity.y(), 0D) - Math.max(0D, tuning.scalar(ACCEL, 0.35D));
    return velocity.withY(Math.max(-terminal, falling));
  }

  private static double gravity(MotionTuning tuning) {
    double scale = tuning.scalar(GRAVITY, 1.6D);
    return Double.isFinite(scale) ? Math.max(1D, Math.min(4D, scale)) : 1D;
  }
}

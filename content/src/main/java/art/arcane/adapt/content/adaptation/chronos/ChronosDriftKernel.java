package art.arcane.adapt.content.adaptation.chronos;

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
 * Pocket Watch on the client: while the trigger is held in a fall, gravity is scaled down and descent is clamped, for
 * at most {@link #BUDGET} ticks per airtime. {@link #HOVER} ticks of that budget, when set, hold the player still in
 * the air. Phase 1 is drifting and its tick count is the airtime spent; landing resets it.
 */
public final class ChronosDriftKernel implements MotionAbility {
  public static final Id ID = Id.adapt("chronos/pocket_watch");
  public static final String GRAVITY = "gravity";
  public static final String MAX_FALL = "maxFall";
  public static final String BUDGET = "budget";
  public static final String HOVER = "hover";
  public static final int DRIFTING = 1;
  private static final int SPENT = 2;

  private final Id trigger;

  public ChronosDriftKernel(Id trigger) {
    this.trigger = Objects.requireNonNull(trigger, "trigger");
  }

  @Override
  public MotionResult step(MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) {
    MotionState aged = state.aged();
    if (body.onGround() || body.fluid() != MotionBody.Fluid.NONE) {
      return MotionResult.pass(aged.phase() == 0 ? aged : aged.enter(0, Vec3.ZERO));
    }
    if (aged.phase() == SPENT || !input.down(trigger)) {
      return MotionResult.pass(aged);
    }
    Vec3 velocity = body.velocity();
    if (aged.phase() != DRIFTING && velocity.y() >= 0D) {
      return MotionResult.pass(aged);
    }
    MotionState drifting = aged.phase() == DRIFTING ? aged : aged.enter(DRIFTING, Vec3.ZERO);
    int budget = (int) Math.max(0D, tuning.scalar(BUDGET, 60D));
    if (drifting.phaseTicks() >= budget) {
      return MotionResult.pass(drifting.enter(SPENT, Vec3.ZERO));
    }
    int hover = (int) Math.max(0D, tuning.scalar(HOVER, 0D));
    if (drifting.phaseTicks() < hover) {
      return MotionResult.act(drifting, new Vec3(velocity.x(), 0D, velocity.z())).withGravity(0D);
    }
    double maxFall = Math.max(0.01D, tuning.scalar(MAX_FALL, 0.12D));
    Vec3 clamped = new Vec3(velocity.x(), Math.max(velocity.y(), -maxFall), velocity.z());
    MotionResult result = MotionResult.act(drifting, clamped).withGravity(clamp(tuning.scalar(GRAVITY, 0.2D)));
    return drifting.phaseTicks() == 0 ? result.withCue(FxCue.of(ChronosCues.SLOWFALL)) : result;
  }

  private static double clamp(double value) {
    return Double.isFinite(value) ? Math.max(0D, Math.min(1D, value)) : 1D;
  }
}

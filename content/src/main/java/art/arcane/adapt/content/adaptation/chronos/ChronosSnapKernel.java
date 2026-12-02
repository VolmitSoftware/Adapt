package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.Objects;

/**
 * A predicted snap back to a point the server armed: Instant Recall's oldest snapshot, the last ground
 * Void Watch saw. The server re-grants the kernel with the target in the tuning ({@link #X}, {@link #Y}, {@link #Z}
 * and {@link #ARMED}); on the trigger the client covers the whole way in one tick and stops there.
 */
public final class ChronosSnapKernel implements MotionAbility {
  public static final Id RECALL = Id.adapt("chronos/recall");
  /** A snap only the server starts, through {@code MotionPort.enter} with {@link #SNAPPING} and the target. */
  public static final Id SERVER_SNAP = Id.adapt("chronos/server_snap");
  public static final int SNAPPING = 2;
  public static final String ARMED = "armed";
  public static final String X = "x";
  public static final String Y = "y";
  public static final String Z = "z";
  public static final String MAX_DISTANCE = "maxDistance";
  public static final String COOLDOWN = "cooldown";
  private static final int STOPPING = 1;

  private final Id trigger;
  private final Id cue;
  private final boolean sneaking;

  /** {@code sneaking}: the trigger counts only while sneak is held, as Rewind's sneak and swap does. */
  public ChronosSnapKernel(Id trigger, Id cue, boolean sneaking) {
    this.trigger = Objects.requireNonNull(trigger, "trigger");
    this.cue = Objects.requireNonNull(cue, "cue");
    this.sneaking = sneaking;
  }

  /** The tuning that arms a snap to {@code target}. */
  public static MotionTuning armed(int level, Vec3 target, double maxDistance) {
    return new MotionTuning(level, Map.of(ARMED, 1D, X, target.x(), Y, target.y(), Z, target.z(),
        MAX_DISTANCE, maxDistance));
  }

  @Override
  public MotionResult step(MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) {
    MotionState aged = state.aged();
    if (aged.phase() == STOPPING) {
      return MotionResult.act(aged.enter(0, Vec3.ZERO), Vec3.ZERO);
    }
    if (aged.phase() == SNAPPING) {
      Vec3 target = aged.memory();
      Vec3 offset = target.subtract(body.position());
      FxCue played = new FxCue(cue, ChronosCues.offset(offset.x(), offset.y(), offset.z()));
      return MotionResult.blink(aged.enter(STOPPING, Vec3.ZERO), offset).departedFrom(body.position()).phasing(1)
          .withCue(played);
    }
    if (tuning.scalar(ARMED, 0D) < 0.5D || aged.cooldownTicks() > 0 || !input.pressed(trigger)
        || sneaking && !input.down(VanillaAction.SNEAK)) {
      return MotionResult.pass(aged);
    }
    Vec3 offset = offset(body.position(), tuning);
    if (offset == null) {
      return MotionResult.pass(aged);
    }
    int cooldown = (int) Math.max(0D, tuning.scalar(COOLDOWN, 20D));
    FxCue played = new FxCue(cue, ChronosCues.offset(offset.x(), offset.y(), offset.z()));
    return MotionResult.blink(aged.withCooldown(cooldown).enter(STOPPING, Vec3.ZERO), offset)
        .departedFrom(body.position()).phasing(1).withCue(played);
  }

  /** The way from {@code position} to the armed target, or null when it is unset, invalid or out of reach. */
  static Vec3 offset(Vec3 position, MotionTuning tuning) {
    double x = tuning.scalar(X, Double.NaN);
    double y = tuning.scalar(Y, Double.NaN);
    double z = tuning.scalar(Z, Double.NaN);
    if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
      return null;
    }
    Vec3 offset = new Vec3(x - position.x(), y - position.y(), z - position.z());
    double max = tuning.scalar(MAX_DISTANCE, 64D);
    return offset.lengthSquared() > max * max ? null : offset;
  }
}

package art.arcane.adapt.api.motion;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * What a kernel decided for one tick. A null velocity leaves the body's own; {@code gravityScale} 1 is normal gravity.
 * {@code holdPose} is a vanilla pose to keep this tick, crouching or swimming only. {@code acted} marks a tick the
 * server must validate and may answer with a correction. {@code displacement} is an instant local-frame move applied
 * before velocity, for blinks; {@code noCollideTicks} lets the body pass through blocks for that many ticks, starting
 * this one. {@code departure} is the world position the body left, filled in by the runtime when it applies a
 * displacement, so listeners can still read where a blink started. {@code turnYaw}, when set, turns the body to that
 * world yaw in degrees on this tick, such as a blink that lands facing a mob. {@code climbFall}, when above 0, lets the
 * body descend a climbable this tick at up to that many blocks per tick instead of vanilla's 0.15. {@code sinks} lets a
 * phasing body moving down pass the floor under it as far as this tick's velocity carries it.
 */
@ApiStatus.Experimental
public record MotionResult(MotionState state, @Nullable Vec3 velocity, double gravityScale, @Nullable Pose holdPose,
                           int chargeSpend, @Nullable FxCue cue, boolean acted, @Nullable Vec3 displacement,
                           int noCollideTicks, @Nullable Vec3 departure, @Nullable Float turnYaw,
                           double climbFall, boolean sinks) {
  public MotionResult {
    Objects.requireNonNull(state, "state");
  }

  /** Nothing happened this tick. */
  public static MotionResult pass(MotionState state) {
    return new MotionResult(state, null, 1.0D, null, 0, null, false, null, 0, null, null, 0.0D, false);
  }

  /** The ability acted and set the body's local velocity. */
  public static MotionResult act(MotionState state, Vec3 velocity) {
    return new MotionResult(state, Objects.requireNonNull(velocity, "velocity"), 1.0D, null, 0, null, true, null, 0,
        null, null, 0.0D, false);
  }

  /** The ability acted and moved the body at once by a local offset, keeping its velocity. */
  public static MotionResult blink(MotionState state, Vec3 offset) {
    return new MotionResult(state, null, 1.0D, null, 0, null, true, Objects.requireNonNull(offset, "offset"), 0, null,
        null, 0.0D, false);
  }

  public MotionResult withGravity(double scale) {
    return new MotionResult(state, velocity, scale, holdPose, chargeSpend, cue, acted, displacement, noCollideTicks,
        departure, turnYaw, climbFall, sinks);
  }

  public MotionResult withPose(Pose pose) {
    return new MotionResult(state, velocity, gravityScale, pose, chargeSpend, cue, acted, displacement, noCollideTicks,
        departure, turnYaw, climbFall, sinks);
  }

  public MotionResult spending(int charges) {
    return new MotionResult(state, velocity, gravityScale, holdPose, charges, cue, acted, displacement, noCollideTicks,
        departure, turnYaw, climbFall, sinks);
  }

  public MotionResult withCue(FxCue played) {
    return new MotionResult(state, velocity, gravityScale, holdPose, chargeSpend, played, acted, displacement,
        noCollideTicks, departure, turnYaw, climbFall, sinks);
  }

  public MotionResult displacing(Vec3 offset) {
    return new MotionResult(state, velocity, gravityScale, holdPose, chargeSpend, cue, acted, offset, noCollideTicks,
        departure, turnYaw, climbFall, sinks);
  }

  public MotionResult phasing(int ticks) {
    return new MotionResult(state, velocity, gravityScale, holdPose, chargeSpend, cue, acted, displacement, ticks,
        departure, turnYaw, climbFall, sinks);
  }

  public MotionResult departedFrom(Vec3 position) {
    return new MotionResult(state, velocity, gravityScale, holdPose, chargeSpend, cue, acted, displacement,
        noCollideTicks, position, turnYaw, climbFall, sinks);
  }

  public MotionResult climbing(double maxFall) {
    return new MotionResult(state, velocity, gravityScale, holdPose, chargeSpend, cue, acted, displacement,
        noCollideTicks, departure, turnYaw, maxFall, sinks);
  }

  public MotionResult turning(float yaw) {
    return new MotionResult(state, velocity, gravityScale, holdPose, chargeSpend, cue, acted, displacement,
        noCollideTicks, departure, yaw, climbFall, sinks);
  }

  public MotionResult sinking() {
    return new MotionResult(state, velocity, gravityScale, holdPose, chargeSpend, cue, acted, displacement,
        noCollideTicks, departure, turnYaw, climbFall, true);
  }
}

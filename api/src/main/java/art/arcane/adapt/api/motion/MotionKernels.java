package art.arcane.adapt.api.motion;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/** Kernels shared by many abilities. */
@ApiStatus.Experimental
public final class MotionKernels {
  /** Most a jump press can have lifted the feet by the time kernels see it: one tick of a vanilla jump. */
  private static final double TAKEOFF_RISE = 0.6D;

  private MotionKernels() {
  }

  /**
   * How far the feet rose off the floor this tick: 0 on the ground, the height of the jump's first tick when the
   * jump press already lifted the body before kernels run, or -1 when airborne otherwise. Kernels that need the
   * ground on a press of a jump-key binding test this instead of {@link MotionBody#onGround()}.
   */
  public static double takeoffRise(MotionBody body) {
    if (body.onGround()) {
      return 0.0D;
    }
    if (body.velocity().y() <= 0.0D) {
      return -1.0D;
    }
    return body.ledgeBelow(TAKEOFF_RISE);
  }

  /** The kernel for dashes, hops and vaults that push the acting player once per press of their own binding. */
  public static MotionAbility impulseOnInput(ImpulseSpec spec) {
    Objects.requireNonNull(spec, "spec");
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (!input.pressed(spec.trigger()) || aged.cooldownTicks() > 0 || aged.charges() < spec.chargeCost()) {
        return MotionResult.pass(aged);
      }
      if (spec.where() == ImpulseSpec.Where.GROUND && takeoffRise(body) < 0.0D
          || spec.where() == ImpulseSpec.Where.AIR && body.onGround()) {
        return MotionResult.pass(aged);
      }
      Vec3 look = input.look();
      double speed = tuning.scalar("speed", spec.speed());
      double lift = tuning.scalar("lift", spec.lift());
      Vec3 velocity = new Vec3(look.x() * speed, look.y() * speed + lift, look.z() * speed);
      MotionResult result = MotionResult.act(aged.withCooldown(spec.cooldownTicks()), velocity)
          .spending(spec.chargeCost());
      return spec.cue() == null ? result : result.withCue(FxCue.of(spec.cue()));
    };
  }
}

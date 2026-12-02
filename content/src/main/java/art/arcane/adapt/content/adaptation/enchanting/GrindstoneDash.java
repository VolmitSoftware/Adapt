package art.arcane.adapt.content.adaptation.enchanting;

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

/**
 * Grindstone Spring's banked air dash as a movement kernel: in mid air, a press of the binding spends one banked charge
 * and dashes along the flat look. While the binding follows Attack the player must also be sneaking; on a key of its
 * own the press alone dashes. The tuning scalars {@code speed} and
 * {@code lift} set the push.
 */
public final class GrindstoneDash {
  public static final Id BINDING = Id.adapt("enchanting/grindstone_spring");
  public static final Id CUE = Id.adapt("enchanting/spring_dash");
  static final double SPEED = 1.2D;
  static final double LIFT = 0.25D;
  static final int COOLDOWN_TICKS = 6;

  private GrindstoneDash() {
  }

  public static MotionAbility kernel() {
    return GrindstoneDash::step;
  }

  static MotionResult step(MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) {
    MotionState aged = state.aged();
    if (!input.pressed(BINDING) || input.following(BINDING) && !input.down(VanillaAction.SNEAK) || body.onGround() || aged.charges() < 1
        || aged.cooldownTicks() > 0) {
      return MotionResult.pass(aged);
    }
    Vec3 look = input.look();
    Vec3 flat = new Vec3(look.x(), 0D, look.z());
    if (flat.lengthSquared() < 1.0E-6D) {
      return MotionResult.pass(aged);
    }
    Vec3 direction = flat.normalize();
    double speed = tuning.scalar("speed", SPEED);
    double lift = tuning.scalar("lift", LIFT);
    return MotionResult.act(aged.withCooldown(COOLDOWN_TICKS), new Vec3(direction.x() * speed, lift,
            direction.z() * speed))
        .spending(1)
        .withCue(FxCue.of(CUE));
  }
}

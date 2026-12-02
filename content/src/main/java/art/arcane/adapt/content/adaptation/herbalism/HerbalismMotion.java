package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.motion.WallContact;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Herbalism's predicted movement kernels and the pure orderings its waves use. */
public final class HerbalismMotion {
  public static final Id DRIFT_BINDING = Id.adapt("herbalism/dandelion_drift");

  public static final Id DANDELION_DRIFT = Id.adapt("herbalism/dandelion_drift");
  public static final Id HUNGRY_SIDESTEP = Id.adapt("herbalism/hungry_sidestep");
  public static final Id GROWN_FOOTHOLDS = Id.adapt("herbalism/grown_footholds");

  private HerbalismMotion() {
  }

  /** Holding the drift binding while falling sinks at a fixed slow rate. Charges mean the food is paid. */
  public static final MotionAbility DRIFT = (MotionBody body, MotionInput input, MotionState state,
                                             MotionTuning tuning) -> {
    MotionState aged = state.aged();
    double rate = Math.max(0.02D, tuning.scalar("rate", 0.08D));
    if (aged.charges() <= 0 || body.onGround() || !input.down(DRIFT_BINDING) || body.velocity().y() >= -rate) {
      return MotionResult.pass(aged);
    }
    return MotionResult.act(aged, body.velocity().withY(-rate)).withGravity(0D);
  };

  /** One charged step aside, to the side the player strafes or else to the right of the look. */
  public static final MotionAbility SIDESTEP = (MotionBody body, MotionInput input, MotionState state,
                                                MotionTuning tuning) -> {
    MotionState aged = state.aged();
    if (aged.charges() <= 0) {
      return MotionResult.pass(aged);
    }
    double speed = tuning.scalar("speed", 0.6D);
    Vec3 side = side(input.look(), input.strafe());
    Vec3 velocity = new Vec3(side.x() * speed, Math.max(body.velocity().y(), 0.15D), side.z() * speed);
    return MotionResult.act(aged, velocity).spending(1);
  };

  /** Clinging to a wall slides down at vine-climbing speed while the ability is charged. */
  public static final MotionAbility FOOTHOLDS = (MotionBody body, MotionInput input, MotionState state,
                                                 MotionTuning tuning) -> {
    MotionState aged = state.aged();
    if (aged.charges() <= 0 || body.onGround()) {
      return MotionResult.pass(aged);
    }
    Optional<WallContact> wall = body.wallContact(0.4D);
    double slide = tuning.scalar("slide", 0.15D);
    if (wall.isEmpty() || body.velocity().y() >= -slide) {
      return MotionResult.pass(aged);
    }
    return MotionResult.act(aged, body.velocity().withY(-slide)).withGravity(0D);
  };

  /** The horizontal unit vector to one side of {@code look}: left for a positive strafe, right otherwise. */
  static Vec3 side(Vec3 look, float strafe) {
    double length = Math.sqrt((look.x() * look.x()) + (look.z() * look.z()));
    if (length < 1.0E-6D) {
      return new Vec3(1D, 0D, 0D);
    }
    double x = look.x() / length;
    double z = look.z() / length;
    return strafe > 0F ? new Vec3(z, 0D, -x) : new Vec3(-z, 0D, x);
  }

  /** {dx, dz} offsets nearest the centre first: the order a field sweep or growth wave runs in. */
  public static List<int[]> sweepOrder(List<int[]> offsets) {
    List<int[]> ordered = new ArrayList<>(offsets);
    ordered.sort(Comparator.comparingInt((int[] offset) -> (offset[0] * offset[0]) + (offset[1] * offset[1])));
    return ordered;
  }
}

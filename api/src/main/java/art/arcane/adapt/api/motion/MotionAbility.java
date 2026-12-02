package art.arcane.adapt.api.motion;

import org.jetbrains.annotations.ApiStatus;

/**
 * A movement kernel: one tick of an ability as a pure function. It runs on the client for prediction and on the
 * server for validation, so it reads nothing but its arguments and keeps no fields that change.
 */
@ApiStatus.Experimental
@FunctionalInterface
public interface MotionAbility {
  MotionResult step(MotionBody body, MotionInput input, MotionState state, MotionTuning tuning);

  /**
   * Whether the kernel runs only while its player rides, against the vehicle the player steers instead of the player.
   * Other kernels do not run while riding.
   */
  default boolean mounted() {
    return false;
  }

  /** {@code kernel} as a {@linkplain #mounted() mounted} kernel. */
  static MotionAbility mounted(MotionAbility kernel) {
    return new MotionAbility() {
      @Override
      public MotionResult step(MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) {
        return kernel.step(body, input, state, tuning);
      }

      @Override
      public boolean mounted() {
        return true;
      }
    };
  }
}

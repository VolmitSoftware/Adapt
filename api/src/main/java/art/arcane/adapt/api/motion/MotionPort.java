package art.arcane.adapt.api.motion;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

/**
 * The server side of declared movement kernels. Where {@link #available()} is false no kernel runs and content keeps
 * its event handlers and velocity pushes.
 */
@ApiStatus.Experimental
public interface MotionPort {
  MotionPort NONE = new MotionPort() {
  };

  static MotionPort current() {
    return Engine.port(MotionPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  /** Lets the player use the kernel with this tuning, replacing any earlier tuning. */
  default void grant(PlayerRef player, Id kernel, MotionTuning tuning) {
  }

  default void revoke(PlayerRef player, Id kernel) {
  }

  default MotionState state(PlayerRef player, Id kernel) {
    return MotionState.IDLE;
  }

  /** Sets charges and cooldown; the kernel's own phase is left alone. */
  default void charge(PlayerRef player, Id kernel, int charges, int cooldownTicks) {
  }

  /** Sets charges, cooldown and the kernel's remembered vector, such as a blink target; the phase is left alone. */
  default void charge(PlayerRef player, Id kernel, int charges, int cooldownTicks, Vec3 memory) {
  }

  /** Starts a granted kernel in {@code phase} with {@code memory}; the client predicts the move from there. */
  default boolean enter(PlayerRef player, Id kernel, int phase, Vec3 memory) {
    return false;
  }

  /** A server-given push in world space that the client applies as its own predicted motion. */
  default boolean impulse(PlayerRef player, Vec3 velocity) {
    return false;
  }

  default Subscription onAct(Id kernel, MotionListener listener) {
    return Subscription.NONE;
  }

  /** Seats the player on {@code mount} so the mount's predicted kernels run for them. */
  default boolean mount(PlayerRef player, EntityRef mount) {
    return false;
  }
}

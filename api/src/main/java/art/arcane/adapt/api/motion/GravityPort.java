package art.arcane.adapt.api.motion;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.ApiStatus;

/**
 * Gravity frames. Adapt only ever adds and clears its own turns; a turn from another source, such as a portal, stays
 * and composes. Where {@link #available()} is false every player is in {@link Orientation#WORLD}.
 */
@ApiStatus.Experimental
public interface GravityPort {
  GravityPort NONE = new GravityPort() {
  };

  static GravityPort current() {
    return Engine.port(GravityPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  default Orientation of(PlayerRef player) {
    return Orientation.WORLD;
  }

  /**
   * Applies one relative turn. A turn whose new down is the world floor clears Adapt's turns instead, so the player is
   * back in world gravity. False when the rules of {@code spec} or the fit test refuse it.
   */
  default boolean turn(PlayerRef player, Turn turn, ShiftSpec spec) {
    return false;
  }

  /** How many of Adapt's turns the player carries. */
  default int depth(PlayerRef player) {
    return 0;
  }

  /** Clears Adapt's turns and nobody else's. */
  default void restore(PlayerRef player, RestoreReason reason) {
  }

  default Subscription onTurn(GravityListener listener) {
    return Subscription.NONE;
  }
}

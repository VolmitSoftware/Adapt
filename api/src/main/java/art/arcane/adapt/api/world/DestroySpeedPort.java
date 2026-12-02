package art.arcane.adapt.api.world;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;

/**
 * Changes how fast a player breaks one block, so client and server agree on the crack speed. Where
 * {@link #available()} is false no hook runs and content keeps its break-cancel handlers.
 */
@ApiStatus.Experimental
public interface DestroySpeedPort {
  DestroySpeedPort NONE = new DestroySpeedPort() {
  };

  static DestroySpeedPort current() {
    return Engine.port(DestroySpeedPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  default Subscription onDestroySpeed(SpeedHook hook) {
    return Subscription.NONE;
  }

  @FunctionalInterface
  interface SpeedHook {
    /** The new speed; return {@code speed} to leave it, 0 to make the block unbreakable for this player. */
    float speed(PlayerRef breaker, BlockRef block, float speed);
  }
}

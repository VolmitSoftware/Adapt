package art.arcane.adapt.api.world;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.ApiStatus;

/**
 * Lets chosen players past the anvil's "Too Expensive!" refusal. While a hook lifts it for a player, their anvil works
 * out the result whatever its cost, and the refusal is judged on the cost left after the anvil prepare handlers: a
 * result still costing {@link #VANILLA_LIMIT} levels or more is taken away outside creative. Where
 * {@link #available()} is false the vanilla refusal stays.
 */
@ApiStatus.Experimental
public interface AnvilLimitPort {
  /** Vanilla refuses an anvil result costing this many levels or more outside creative. */
  int VANILLA_LIMIT = 40;

  AnvilLimitPort NONE = new AnvilLimitPort() {
  };

  static AnvilLimitPort current() {
    return Engine.port(AnvilLimitPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  default Subscription onLift(LiftHook hook) {
    return Subscription.NONE;
  }

  @FunctionalInterface
  interface LiftHook {
    /** Whether the player's anvil works past the vanilla limit. Called on the player's thread. */
    boolean lifts(PlayerRef player);
  }
}

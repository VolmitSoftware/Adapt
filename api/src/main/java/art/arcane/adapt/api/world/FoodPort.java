package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.Optional;

/**
 * Items that are food for one player only: they eat it with the vanilla use animation, use time and hunger rules.
 * Where {@link #available()} is false the grants report false and content keeps its interact handlers.
 */
@ApiStatus.Experimental
public interface FoodPort {
  FoodPort NONE = new FoodPort() {
  };

  static FoodPort current() {
    return Engine.port(FoodPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  /** Makes {@code item} food for the player, replacing an earlier grant for the same item. */
  default boolean grant(PlayerRef player, Id item, FoodSpec spec) {
    return false;
  }

  default void revoke(PlayerRef player, Id item) {
  }

  default Optional<FoodSpec> of(PlayerRef player, Id item) {
    return Optional.empty();
  }
}

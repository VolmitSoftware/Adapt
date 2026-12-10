package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.internal.Presentation;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.ApiStatus;

/**
 * The level cost an anvil shows a player. Where {@link #available()} is false the call reports false and content
 * keeps its chat line.
 */
@ApiStatus.Experimental
public interface AnvilCostPort {
  AnvilCostPort NONE = new AnvilCostPort() {
  };

  static AnvilCostPort current() {
    return Presentation.port(AnvilCostPort.class, Engine.port(AnvilCostPort.class, NONE));
  }

  default boolean available() {
    return false;
  }

  /**
   * Shows {@code vanillaCost} struck through beside {@code reducedCost} for the anvil the player has open now. The
   * caller still charges the reduced cost.
   */
  default boolean show(PlayerRef player, int vanillaCost, int reducedCost) {
    return false;
  }
}

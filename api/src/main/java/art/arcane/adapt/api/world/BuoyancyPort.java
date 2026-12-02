package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

/**
 * Entities floating in a fluid they would sink in, such as an item on lava. Where {@link #available()} is false the
 * call reports false and content keeps its velocity loop.
 */
@ApiStatus.Experimental
public interface BuoyancyPort {
  BuoyancyPort NONE = new BuoyancyPort() {
  };

  static BuoyancyPort current() {
    return Engine.port(BuoyancyPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  /**
   * Makes {@code entity} float on {@code fluid}, {@code minecraft:water} or {@code minecraft:lava}, for
   * {@code ticks}, 0 until cleared. An item floating on lava does not burn.
   */
  default boolean buoyant(EntityRef entity, Id fluid, int ticks) {
    return false;
  }

  default void clear(EntityRef entity) {
  }
}

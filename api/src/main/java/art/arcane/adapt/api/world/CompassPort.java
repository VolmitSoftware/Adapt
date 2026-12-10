package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.internal.Presentation;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;

/**
 * Points a compass stack's needle at a location through its target component. Where {@link #available()} is false
 * the calls report false and content keeps its HUD readout.
 */
@ApiStatus.Experimental
public interface CompassPort {
  CompassPort NONE = new CompassPort() {
  };

  static CompassPort current() {
    return Presentation.port(CompassPort.class, Engine.port(CompassPort.class, NONE));
  }

  default boolean available() {
    return false;
  }

  default boolean point(ItemRef compass, Loc target) {
    return false;
  }

  default boolean clear(ItemRef compass) {
    return false;
  }
}

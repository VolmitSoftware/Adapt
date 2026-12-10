package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.internal.Presentation;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;

/**
 * Shockwave visuals on capable clients. Where {@link #available()} is false the call reports false and content draws
 * its particle ring.
 */
@ApiStatus.Experimental
public interface ShockPort {
  ShockPort NONE = new ShockPort() {
  };

  static ShockPort current() {
    return Presentation.port(ShockPort.class, Engine.port(ShockPort.class, NONE));
  }

  default boolean available() {
    return false;
  }

  default boolean shock(Loc center, ShockSpec spec) {
    return false;
  }
}

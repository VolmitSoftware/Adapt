package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;

import java.util.Optional;

/** Filled maps made by content. Where {@link #available()} is false the call is empty and content keeps its own. */
@ApiStatus.Experimental
public interface MapPort {
  MapPort NONE = new MapPort() {
  };

  static MapPort current() {
    return Engine.port(MapPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  /** A new filled map centred on {@code center} at {@code scale} 0 to 4, already tracking for {@code player}. */
  default Optional<ItemRef> create(PlayerRef player, Loc center, int scale) {
    return Optional.empty();
  }
}

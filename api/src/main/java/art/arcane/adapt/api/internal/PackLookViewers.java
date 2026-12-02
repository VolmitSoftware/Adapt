package art.arcane.adapt.api.internal;

import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.ApiStatus;

/** Which online players' clients loaded the server's Adapt pack, effect models included. */
@ApiStatus.Internal
public interface PackLookViewers {
  PackLookViewers NONE = new PackLookViewers() {
  };

  default boolean loaded(PlayerRef viewer) {
    return false;
  }
}

package art.arcane.adapt.api.internal;

import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.ApiStatus;

/** Which client features each online player negotiated. */
@ApiStatus.Internal
public interface ClientFeatures {
  ClientFeatures NONE = new ClientFeatures() {
  };

  default boolean renders(PlayerRef viewer, ClientFeature feature) {
    return false;
  }
}

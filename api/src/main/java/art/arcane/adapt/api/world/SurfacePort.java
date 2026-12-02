package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.Optional;

/**
 * Surfaces that are solid for one player: the collision shape exists on that player's client and the server honours
 * it for that player only. Where {@link #available()} is false every grant is empty and content keeps its velocity
 * hops and teleports.
 */
@ApiStatus.Experimental
public interface SurfacePort {
  SurfacePort NONE = new SurfacePort() {
  };

  static SurfacePort current() {
    return Engine.port(SurfacePort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  /** Grants the surface, replacing one the player holds under the same key. */
  default Optional<Surface> grant(PlayerRef player, SurfaceSpec spec) {
    return Optional.empty();
  }

  default Optional<Surface> of(PlayerRef player, Id key) {
    return Optional.empty();
  }

  /** Grants the surface to a mob, such as a pet walking the owner's lava; the server moves it, no client predicts. */
  default Optional<Surface> grantEntity(EntityRef entity, SurfaceSpec spec) {
    return Optional.empty();
  }

  default Optional<Surface> ofEntity(EntityRef entity, Id key) {
    return Optional.empty();
  }
}

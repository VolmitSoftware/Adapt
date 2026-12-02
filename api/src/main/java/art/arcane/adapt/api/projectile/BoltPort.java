package art.arcane.adapt.api.projectile;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * Styled projectiles that home, bounce, deflect or pin as one entity. Where {@link #available()} is false every call
 * is empty and content keeps its existing arrow code.
 */
@ApiStatus.Experimental
public interface BoltPort {
  BoltPort NONE = new BoltPort() {
  };

  static BoltPort current() {
    return Engine.port(BoltPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  default Optional<Bolt> fire(EntityRef shooter, Loc from, Vec3 velocity, BoltSpec spec) {
    return Optional.empty();
  }

  /** Replaces a vanilla projectile in flight with a bolt that keeps its shooter, position and velocity. */
  default Optional<Bolt> adopt(ProjectileRef projectile, BoltSpec spec) {
    return Optional.empty();
  }

  /**
   * Sends a vanilla projectile in flight back the way it came as the same entity, scaled by {@code speed}, owned by
   * {@code newOwner} when that is not null.
   */
  default boolean reverse(ProjectileRef projectile, @Nullable EntityRef newOwner, double speed) {
    return false;
  }
}

package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** Who owns a bound golem. */
final class GolemOwners {
  private GolemOwners() {
  }

  /** The online owner of the bound golem {@code entity} is, or that shot {@code entity}; null for anything else. */
  static @Nullable PlayerRef owner(@Nullable EntityRef entity) {
    EntityRef source = entity instanceof ProjectileRef projectile && projectile.shooter() != null ? projectile.shooter() : entity;
    if (source == null) {
      return null;
    }
    UUID owner = GolemancyRuntime.handle(source).map(GolemHandle::owner).orElse(null);
    PlayerRef player = owner == null ? null : AdaptApi.platform().host().player(owner);
    return player != null && player.isOnline() ? player : null;
  }

  /** Whether {@code entity} is a bound golem of {@code player}. */
  static boolean ownedBy(EntityRef entity, PlayerRef player) {
    return GolemancyRuntime.handle(entity).map(GolemHandle::owner).filter(player.uuid()::equals).isPresent();
  }
}

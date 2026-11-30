package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The bound golems of a player that the Ranged pair abilities with Golemancy read. */
final class OwnedGolems {
  private OwnedGolems() {
  }

  /** The player's awake golems within {@code radius}, nearest first. */
  static List<MobRef> near(PlayerRef player, double radius) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return List.of();
    }
    Loc at = player.location();
    List<MobRef> near = new ArrayList<>();
    for (GolemHandle handle : registry.get().loadedOf(player.uuid())) {
      MobRef golem = handle.entity();
      if (!handle.isRetired() && !handle.isDormant() && golem != null && golem.isValid() && !golem.isDead()
          && golem.location().sameWorld(at) && golem.location().distanceSquared(at) <= radius * radius) {
        near.add(golem);
      }
    }
    near.sort((MobRef a, MobRef b) -> Double.compare(a.location().distanceSquared(at), b.location().distanceSquared(at)));
    return near;
  }

  /** Whether {@code entity} is a golem bound to {@code player}. */
  static boolean ownedBy(EntityRef entity, UUID player) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    return registry.isPresent() && registry.get().ownerOf(entity).map(player::equals).orElse(false);
  }

  /** The owner of a bound golem, if {@code entity} is one. */
  static Optional<UUID> ownerOf(EntityRef entity) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    return registry.isEmpty() ? Optional.empty() : registry.get().ownerOf(entity);
  }
}

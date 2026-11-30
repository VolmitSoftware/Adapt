package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** The player's own awake golems, for the Unarmed abilities that work with them. */
final class UnarmedGolems {
  private UnarmedGolems() {
  }

  /** The awake golem behind {@code entity}, if it is one. */
  static Optional<GolemHandle> of(@Nullable EntityRef entity) {
    if (!(entity instanceof MobRef)) {
      return Optional.empty();
    }
    return GolemancyRuntime.handle(entity).filter(UnarmedGolems::awake);
  }

  /** The awake golems of {@code owner} with one of {@code bodies} within {@code radius} of {@code at}. */
  static List<GolemHandle> near(UUID owner, Loc at, double radius, Set<GolemBody> bodies) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return List.of();
    }
    List<GolemHandle> near = new ArrayList<>();
    double reach = radius * radius;
    for (GolemHandle handle : registry.get().loadedOf(owner)) {
      if (!awake(handle) || !bodies.contains(handle.body())) {
        continue;
      }
      Loc golem = handle.entity().location();
      if (golem.sameWorld(at) && golem.distanceSquared(at) <= reach) {
        near.add(handle);
      }
    }
    return near;
  }

  static boolean awake(GolemHandle handle) {
    MobRef body = handle.entity();
    return !handle.isRetired() && !handle.isDormant() && body != null && body.isValid() && !body.isDead();
  }
}

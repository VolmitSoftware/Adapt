package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/** A player's own loaded golems as the Excavation abilities need them. */
final class Golems {
  private Golems() {
  }

  /** The player's nearest loaded golem carrying {@code core} within {@code radius}, or null. */
  static @Nullable GolemHandle nearest(PlayerRef player, GolemCoreType core, double radius) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return null;
    }
    GolemHandle best = null;
    double bestDistance = radius * radius;
    for (GolemHandle handle : registry.get().loadedOf(player.uuid())) {
      MobRef body = handle.entity();
      if (body == null || !body.isValid() || handle.isDormant() || !handle.state().cores().contains(core)
          || !body.location().sameWorld(player.location())) {
        continue;
      }
      double distance = body.location().distanceSquared(player.location());
      if (distance <= bestDistance) {
        best = handle;
        bestDistance = distance;
      }
    }
    return best;
  }
}

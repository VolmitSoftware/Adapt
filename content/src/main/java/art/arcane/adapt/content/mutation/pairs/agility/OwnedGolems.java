package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/** The player's own golems, as the Golemancy abilities Agility leads find them. */
final class OwnedGolems {
  private OwnedGolems() {
  }

  /**
   * The player's nearest awake golem within {@code radius} blocks, of {@code core} when it is not null; null when
   * there is none.
   */
  static @Nullable MobRef nearest(PlayerRef player, double radius, @Nullable GolemCoreType core) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return null;
    }
    Loc at = player.location();
    MobRef best = null;
    double bestDistance = radius * radius;
    for (GolemHandle handle : registry.get().loadedOf(player.uuid())) {
      MobRef golem = handle.entity();
      if (handle.isRetired() || handle.isDormant() || golem == null || !golem.isValid() || golem.isDead()
          || !golem.location().sameWorld(at) || (core != null && handle.core() != core)) {
        continue;
      }
      double distance = golem.location().distanceSquared(at);
      if (distance <= bestDistance) {
        bestDistance = distance;
        best = golem;
      }
    }
    return best;
  }
}

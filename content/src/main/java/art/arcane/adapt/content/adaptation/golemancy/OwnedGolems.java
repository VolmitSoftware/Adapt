package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/** The player's loaded, awake bound golems near a point. */
public final class OwnedGolems {
  private OwnedGolems() {
  }

  /** The nearest awake golem of the player within {@code radius} of {@code center} that {@code accepts}. */
  public static @Nullable GolemHandle nearest(PlayerRef owner, Loc center, double radius, Predicate<GolemHandle> accepts) {
    List<GolemHandle> found = within(owner, center, radius, accepts);
    return found.isEmpty() ? null : found.get(0);
  }

  /** Every awake golem of the player within {@code radius} of {@code center} that {@code accepts}, nearest first. */
  public static List<GolemHandle> within(PlayerRef owner, Loc center, double radius, Predicate<GolemHandle> accepts) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return List.of();
    }
    double limit = radius * radius;
    List<Near> near = new ArrayList<>();
    for (GolemHandle handle : registry.get().loadedOf(owner.uuid())) {
      if (handle.isRetired() || handle.isDormant() || !accepts.test(handle)) {
        continue;
      }
      MobRef golem = handle.entity();
      Loc at = golem == null || !golem.isValid() ? null : golem.location();
      if (at == null || !at.sameWorld(center)) {
        continue;
      }
      double distance = at.distanceSquared(center);
      if (distance <= limit) {
        near.add(new Near(handle, distance));
      }
    }
    near.sort(Comparator.comparingDouble(Near::distance));
    List<GolemHandle> ordered = new ArrayList<>(near.size());
    for (Near entry : near) {
      ordered.add(entry.handle());
    }
    return ordered;
  }

  /** True when {@code entity} is a golem bound to {@code player}. */
  public static boolean ownedBy(EntityRef entity, UUID player) {
    return entity != null && player != null && GolemancyRuntime.handle(entity).map((GolemHandle handle) -> player.equals(handle.owner())).orElse(false);
  }

  /** The bodies of the player's awake golems within {@code radius} of the player, nearest first. */
  public static List<MobRef> near(PlayerRef player, double radius) {
    List<GolemHandle> handles = within(player, player.location(), radius, (GolemHandle handle) -> true);
    List<MobRef> bodies = new ArrayList<>(handles.size());
    for (GolemHandle handle : handles) {
      bodies.add(handle.entity());
    }
    return bodies;
  }

  private record Near(GolemHandle handle, double distance) {
  }
}

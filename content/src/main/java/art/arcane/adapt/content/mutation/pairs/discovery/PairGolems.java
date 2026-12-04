package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** The bound golems a player owns, read through the Golemancy runtime. */
public final class PairGolems {
  private PairGolems() {
  }

  /** The player's bound golems within {@code radius}, at most {@code limit}. */
  public static List<GolemHandle> near(PlayerRef owner, double radius, int limit) {
    return near(owner, radius, limit, (GolemHandle handle) -> true);
  }

  /** The player's bound golems within {@code radius} that pass {@code filter}, at most {@code limit}. */
  public static List<GolemHandle> near(PlayerRef owner, double radius, int limit, Predicate<GolemHandle> filter) {
    List<GolemHandle> golems = new ArrayList<>();
    for (EntityRef entity : owner.nearbyEntities(radius, radius, radius)) {
      if (golems.size() >= limit) {
        break;
      }
      GolemHandle handle = GolemancyRuntime.handle(entity).orElse(null);
      if (handle != null && owner.uuid().equals(handle.owner()) && !handle.isDormant() && !handle.isRetired()
          && filter.test(handle)) {
        golems.add(handle);
      }
    }
    return golems;
  }

  /** The bound golem behind {@code damager}, directly or through its projectile, or null. */
  public static @Nullable GolemHandle of(@Nullable EntityRef damager) {
    EntityRef source = damager instanceof ProjectileRef projectile && projectile.shooter() != null ? projectile.shooter() : damager;
    return source == null ? null : GolemancyRuntime.handle(source).orElse(null);
  }
}

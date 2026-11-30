package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** The player's golems near a spot: golems bound to them, and golems they built or own, read from a bounded box. */
final class Golems {
  private Golems() {
  }

  /** The player's living golems within {@code radius} of {@code center}, nearest first, at most 8. */
  static List<LivingRef> near(PlayerRef player, Loc center, double radius) {
    List<LivingRef> golems = new ArrayList<>();
    double reach = radius * radius;
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (entity instanceof LivingRef golem && !golem.isDead() && golem.location().distanceSquared(center) <= reach
          && owns(player, golem)) {
        golems.add(golem);
      }
    }
    golems.sort(Comparator.comparingDouble((LivingRef golem) -> golem.location().distanceSquared(center)));
    return golems.size() > 8 ? List.copyOf(golems.subList(0, 8)) : golems;
  }

  /** Whether {@code golem} is bound to the player, or a golem they built or own. */
  static boolean owns(PlayerRef player, LivingRef golem) {
    Optional<GolemHandle> bound = GolemancyRuntime.handle(golem);
    if (bound.isPresent()) {
      return player.uuid().equals(bound.get().owner()) && !bound.get().isDormant();
    }
    return golem.has(EntityTrait.GOLEM) && (player.uuid().equals(golem.tameOwner())
        || (golem instanceof MobRef mob && mob.isPlayerCreated()));
  }

  /** Whether {@code golem} is bound to a Gatherer core. */
  static boolean gathers(LivingRef golem) {
    return GolemancyRuntime.handle(golem).map((GolemHandle handle) -> handle.core() == GolemCoreType.GATHERER).orElse(false);
  }
}

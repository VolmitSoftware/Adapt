package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** The bound golems of a player that a splash reached. */
final class SplashedGolems {
  private SplashedGolems() {
  }

  /** The awake golems of {@code owner} among {@code reached}. */
  static List<GolemHandle> among(PlayerRef owner, Collection<LivingRef> reached) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return List.of();
    }
    List<GolemHandle> golems = new ArrayList<>();
    for (LivingRef living : reached) {
      registry.get().handle(living)
          .filter((GolemHandle handle) -> owner.uuid().equals(handle.owner()) && !handle.isDormant())
          .ifPresent(golems::add);
    }
    return golems;
  }
}

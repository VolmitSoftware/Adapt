package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/**
 * A parent adaptation's working level for a player. A pair mutates both of its skills, so an original that an upgrade
 * stands in for works at the level that upgrade lends it.
 */
final class Parents {
  private Parents() {
  }

  static int level(PlayerRef player, Id parent) {
    Adaptation<?> adaptation = AdaptApi.content().adaptation(parent).orElse(null);
    if (adaptation == null || !adaptation.isEnabled()) {
      return 0;
    }
    return Mutations.level(adaptation, (Adaptation<?> source) -> source.getActiveLevel(player));
  }

  static boolean learned(PlayerRef player, Id parent) {
    return level(player, parent) > 0;
  }
}

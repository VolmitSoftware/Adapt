package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.platform.entity.PlayerRef;

/**
 * The level a parent adaptation works at for a player. Anyone holding a pair ability has mutated both skills, so an
 * original an upgrade fuses reads level 0 on its own and works at the level the upgrade lends it.
 */
final class Parents {
  private Parents() {
  }

  static int level(Adaptation<?> parent, PlayerRef player) {
    return Mutations.level(parent, (Adaptation<?> adaptation) -> adaptation.getActiveLevel(player));
  }
}

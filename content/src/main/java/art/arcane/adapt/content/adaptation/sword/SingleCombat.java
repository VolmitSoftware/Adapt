package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Duelist's Focus, Riposte Window, Executioner's Edge and Crescent Guard: one-on-one, a riposte gets
 * Executioner's Edge's bonus at any health.
 */
public final class SingleCombat {
  public static final Id ID = Id.adapt("swords/single_combat");
  public static final List<Id> MEMBERS = List.of(SwordsDuelistsFocus.ID, SwordsRiposteWindow.ID, SwordsExecutionersEdge.ID,
      SwordsCrescentGuard.ID);

  private SingleCombat() {
  }

  /**
   * What a riposte on {@code target} multiplies its damage by: Executioner's Edge's bonus in a duel, and 1 on a target
   * low enough that the Edge adds it itself.
   */
  static double riposte(SwordsRiposteWindow riposte, PlayerRef attacker, LivingRef target) {
    if (!riposte.mastery(attacker, ID)
        || !(AdaptApi.content().adaptation(SwordsExecutionersEdge.ID).orElse(null) instanceof SwordsExecutionersEdge edge)
        || !(AdaptApi.content().adaptation(SwordsDuelistsFocus.ID).orElse(null) instanceof SwordsDuelistsFocus focus)) {
      return 1D;
    }
    int level = edge.getActiveLevel(attacker);
    return level > 0 && !edge.executes(target, level) && focus.duel(attacker, target) ? 1D + edge.getBonusDamage(level) : 1D;
  }
}

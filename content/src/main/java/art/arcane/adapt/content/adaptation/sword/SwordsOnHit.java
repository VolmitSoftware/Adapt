package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;

/** Sword on-hit effects for a hit an ability dealt through its own damage, so no skill XP was paid for it. */
public final class SwordsOnHit {
  private SwordsOnHit() {
  }

  /**
   * Lays the attacker's owned sword on-hit effects on {@code target} as if {@code sword} struck it for
   * {@code damage}; a hit that dealt no damage lays nothing.
   */
  public static void apply(PlayerRef attacker, LivingRef target, ItemRef sword, double damage) {
    if (damage > 0D) {
      SwordHits.applyOnHit(attacker, target, sword, false);
    }
  }
}

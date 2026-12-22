package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.platform.entity.PlayerRef;

/** The price in health a TragOul pair ability charges: Crimson Tide's blood first, then the player's own health. */
public final class BloodCost {
  private BloodCost() {
  }

  /** How much a pair can safely spend now. Recheck with pay when the action commits. */
  public static double available(PlayerRef player, double floorHp) {
    Adaptation<?> tide = AdaptApi.content().adaptation(CrimsonTide.ID).orElse(null);
    double blood = tide == null ? 0D : TragoulBlood.blood(tide, player);
    return blood + Math.max(0D, player.health() - Math.max(0D, floorHp));
  }

  /**
   * Takes {@code hp} from the blood reservoir first and then from health, never leaving health below {@code floorHp};
   * with {@code reservoirOnly} health is never touched. Takes nothing and returns false when the payment falls short.
   * Call on the player's thread.
   */
  public static boolean pay(PlayerRef player, double hp, double floorHp, boolean reservoirOnly) {
    if (!(hp > 0D)) {
      return true;
    }
    if (!Double.isFinite(hp)) {
      return false;
    }
    Adaptation<?> tide = AdaptApi.content().adaptation(CrimsonTide.ID).orElse(null);
    double blood = tide == null ? 0D : TragoulBlood.blood(tide, player);
    double spare = reservoirOnly ? 0D : Math.max(0D, player.health() - Math.max(0D, floorHp));
    if (blood + spare < hp) {
      return false;
    }
    double rest = hp - (tide == null ? 0D : TragoulBlood.draw(tide, player, hp));
    if (rest > 1.0E-9D) {
      player.setHealth(Math.max(floorHp, player.health() - rest));
    }
    return true;
  }
}

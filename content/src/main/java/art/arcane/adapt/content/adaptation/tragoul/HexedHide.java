package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** The Mastery of Thorns, Curse of Frailty and Marrow Armor: a bone absorbs more of a hit from an attacker under the curse. */
public final class HexedHide {
  public static final Id ID = Id.adapt("tragoul/hexed_hide");
  public static final List<Id> MEMBERS = List.of(TragoulThorns.ID, TragoulCurseOfFrailty.ID, TragoulMarrowArmor.ID);

  private HexedHide() {
  }

  /** The share of a hit from {@code attacker} a bone of {@code player} absorbs: {@code fraction}, times the Mastery's factor when the attacker is cursed. */
  static double fraction(TragoulMarrowArmor marrow, PlayerRef player, LivingRef attacker, double fraction) {
    if (attacker == null || !marrow.mastery(player, ID) || !TragoulCurseOfFrailty.cursed(attacker)) {
      return fraction;
    }
    return Math.min(1D, fraction * Math.max(1D, marrow.getConfig().masteryHexedHideAbsorbFactor));
  }
}

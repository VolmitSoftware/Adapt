package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** The Mastery of Sucker Punch, Battering Charge and Combo Chain: a sprinting first punch opens the combo at more stacks. */
public final class Rushdown {
  public static final Id ID = Id.adapt("unarmed/rushdown");
  public static final List<Id> MEMBERS = List.of(UnarmedSuckerPunch.ID, UnarmedBatteringCharge.ID, UnarmedComboChain.ID);

  private Rushdown() {
  }

  /** Whether {@code p}'s punch now opens a combo at Rushdown's stacks: sprinting with no live combo. */
  static boolean opens(UnarmedComboChain chain, PlayerRef p, long windowMillis, long now) {
    return p.isSprinting() && chain.mastery(p, ID) && chain.combo.stacks(p, windowMillis, now) == 0;
  }
}

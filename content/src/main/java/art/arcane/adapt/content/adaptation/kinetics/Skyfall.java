package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Meteor Cadence, Windburst, Breachwright, Quake Guard and Rebound Anvil: a mace smash during Rebound
 * Anvil's bounce keeps the fall height it landed with, a few smashes in a row.
 */
public final class Skyfall {
  public static final Id ID = Id.adapt("kinetics/skyfall");
  public static final List<Id> MEMBERS = List.of(KineticsMeteorCadence.ID, KineticsWindburst.ID, KineticsBreachwright.ID,
      KineticsQuakeGuard.ID, KineticsReboundAnvil.ID);
  public static final List<Id> CARRIERS = List.of(KineticsReboundAnvil.ID);

  private Skyfall() {
  }

  /** A smash by {@code p} landed, {@code bouncing} when it came inside the bounce of an earlier one. */
  static void smash(KineticsReboundAnvil anvil, PlayerRef p, boolean bouncing) {
    if (!bouncing || !anvil.mastery(p, ID)) {
      anvil.chain(p, 0);
      return;
    }
    int chained = anvil.chain(p);
    if (chained >= anvil.getSkyfallChains()) {
      return;
    }
    anvil.chain(p, chained + 1);
    anvil.keepFall(p, p.fallDistance());
  }
}

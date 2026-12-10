package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Phalanx Reach, Impale Pin, Dead Zone and Heavy Frame: an enemy you pinned is shoved out of your spear's
 * dead zone, again and again while the pin lasts.
 */
public final class Pikeman {
  public static final Id ID = Id.adapt("kinetics/pikeman");
  public static final List<Id> MEMBERS = List.of(KineticsPhalanxReach.ID, KineticsImpalePin.ID, KineticsDeadZone.ID,
      KineticsHeavyFrame.ID);
  public static final List<Id> CARRIERS = List.of(KineticsImpalePin.ID);

  private Pikeman() {
  }

  /** {@code p}'s Impale Pin pinned {@code target} for {@code durationTicks}. */
  static void pinned(KineticsImpalePin pin, PlayerRef p, LivingRef target, int durationTicks) {
    if (pin.mastery(p, ID)) {
      pin.guard(p, target, durationTicks);
    }
  }
}

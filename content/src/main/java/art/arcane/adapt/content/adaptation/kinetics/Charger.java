package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/**
 * The Mastery of Charge Lance, Lunge Conductor, Mounted Shock and Mass Shift: Charge Lance scores the hits right after
 * a lunge at the lunge's full dash speed.
 */
public final class Charger {
  public static final Id ID = Id.adapt("kinetics/charger");
  public static final List<Id> MEMBERS = List.of(KineticsChargeLance.ID, KineticsLungeConductor.ID, KineticsMountedShock.ID,
      KineticsMassShift.ID);
  public static final List<Id> CARRIERS = List.of(KineticsChargeLance.ID);

  private Charger() {
  }

  /**
   * {@code p}'s lunge just pushed them; {@code unseen} is the assist a client-side lunge adds that the server velocity
   * does not hold yet.
   */
  static void dashed(KineticsLungeConductor conductor, PlayerRef p, double unseen) {
    if (conductor.mastery(p, ID)
        && AdaptApi.content().adaptation(KineticsChargeLance.ID).orElse(null) instanceof KineticsChargeLance lance) {
      Vec3 velocity = p.velocity();
      lance.dashed(p, KineticsChargeLance.horizontalSpeed(velocity.x(), velocity.z()) + Math.max(0D, unseen));
    }
  }

  /** The dash speed Charge Lance scores {@code p}'s hit at: the latest lunge's, while fresh, else 0. */
  static double dashSpeed(KineticsChargeLance lance, PlayerRef p) {
    return lance.mastery(p, ID) ? lance.dash(p) : 0D;
  }
}

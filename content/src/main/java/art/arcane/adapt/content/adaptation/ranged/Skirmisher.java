package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** The Mastery of Lunge Shot, Fetch Shot and Arrow Recovery: the fall after a Lunge Shot kick deals no damage. */
public final class Skirmisher {
  public static final Id ID = Id.adapt("ranged/skirmisher");
  public static final List<Id> MEMBERS = List.of(RangedLungeShot.ID, RangedFetchShot.ID, RangedArrowRecovery.ID);

  private Skirmisher() {
  }
}

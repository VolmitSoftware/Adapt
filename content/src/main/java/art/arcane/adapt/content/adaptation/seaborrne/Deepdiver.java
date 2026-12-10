package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** The Mastery of Organic Oxygen Tank, Dolphin's Grace, Turtle Miner and Hydro Jet: you stay wet for a while after leaving water. */
public final class Deepdiver {
  public static final Id ID = Id.adapt("seaborne/deepdiver");
  public static final List<Id> MEMBERS = List.of(SeaborneOxygen.ID, SeaborneSpeed.ID, SeaborneTurtlesMiningSpeed.ID,
      SeaborneHydroJet.ID);

  private Deepdiver() {
  }

  /** While {@code player} is in water, keeps them wet for {@code millis} after they leave it. */
  public static void drench(Skill<?> seaborne, PlayerRef player, long millis) {
    if (millis > 0L && player.isInWater() && seaborne.mastery(player, ID)) {
      SeaborneWet.stayWet(player.uuid(), System.currentTimeMillis() + millis);
    }
  }
}

package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;

/** The Mastery of Shadow Decoy, Decoy Swap and Smoke Pellet: a pellet thrown while sneaking leaves the decoy where it lands. */
public final class SecondSelf {
  public static final Id ID = Id.adapt("stealth/second_self");
  public static final List<Id> MEMBERS = List.of(StealthShadowDecoy.ID, StealthDecoySwap.ID, StealthSmokePellet.ID);

  private SecondSelf() {
  }

  /** Leaves the thrower's decoy where a pellet thrown while {@code sneaking} came down. */
  static void land(StealthSmokePellet pellet, PlayerRef player, boolean sneaking, Loc landed) {
    if (!sneaking || !pellet.mastery(player, ID)) {
      return;
    }
    StealthShadowDecoy decoy = StealthShadowDecoy.of(pellet.getSkill());
    if (decoy != null) {
      decoy.placeDecoy(player, landed);
    }
  }
}

package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** The Mastery of Wall Jump, Super Jump, Vault and Ladder Slide: more wall grabs before the player must land. */
public final class Freerunner {
  public static final Id ID = Id.adapt("agility/freerunner");
  public static final List<Id> MEMBERS = List.of(AgilityWallJump.ID, AgilitySuperJump.ID, AgilityVault.ID,
      AgilityLadderSlide.ID);
  public static final List<Id> CARRIERS = List.of(AgilityWallJump.ID);

  private Freerunner() {
  }

  /** The wall grabs {@code player} gets on top of Wall Jump's own; 0 without the Mastery. */
  static int grabs(AgilityWallJump wallJump, PlayerRef player) {
    return wallJump.mastery(player, ID) ? Math.max(0, wallJump.getFreerunnerGrabs()) : 0;
  }
}

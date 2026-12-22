package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Cartographer Pulse, Sixth Sense and Trailblazer: Sixth Sense passes over the structure types
 * Trailblazer has already logged for the player, unless they chose one type to sense.
 */
public final class LongRoad {
  public static final Id ID = Id.adapt("discovery/long_road");
  public static final List<Id> MEMBERS = List.of(DiscoveryCartographerPulse.ID, DiscoverySixthSense.ID, DiscoveryTrailblazer.ID);

  private LongRoad() {
  }

  /** Whether Sixth Sense passes over a found {@code structure} for {@code player}. */
  public static boolean skips(DiscoverySixthSense sense, PlayerRef player, Id structure) {
    PlayerProfile data = sense.getPlayer(player);
    return data != null && sense.mastery(player, ID) && sense.preference(player, DiscoverySixthSense.STRUCTURES).type() == null
        && FirstVisits.logged(data, structure);
  }
}

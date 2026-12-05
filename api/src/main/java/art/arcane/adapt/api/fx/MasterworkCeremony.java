package art.arcane.adapt.api.fx;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;
import java.util.List;

/**
 * The visual ceremony when a player masterworks a skill, provided as a service: Adapt looks it up in
 * {@code AdaptApi.services()} each time a skill is masterworked or previewed. Everything it shows must be transient,
 * never change the world and end by itself within a few seconds.
 */
@ApiStatus.Experimental
public interface MasterworkCeremony {
  /** Plays {@code skill}'s ceremony round {@code player} for the players near them; called on the player's thread. */
  void play(Skill<?> skill, PlayerRef player);

  /**
   * Plays the ring of one of {@code skill}'s masterwork groups that gained a level: {@code icons}, one item per member,
   * circle {@code player} and rise; called on the player's thread. Shows nothing unless implemented.
   */
  default void group(Skill<?> skill, List<Id> icons, PlayerRef player) {
  }
}

package art.arcane.adapt.api.fx;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.ApiStatus;

/**
 * The visual ceremony when a player masterworks a skill, provided as a service: Adapt looks it up in
 * {@code AdaptApi.services()} each time a skill is masterworked or previewed. Everything it shows must be transient,
 * never change the world and end by itself within a few seconds.
 */
@ApiStatus.Experimental
public interface MasterworkCeremony {
  /** Plays {@code skill}'s ceremony round {@code player} for the players near them; called on the player's thread. */
  void play(Skill<?> skill, PlayerRef player);
}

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

  /** Providers that only support the earlier icon list still receive that list. */
  default void group(Skill<?> skill, Id mastery, List<Id> icons, PlayerRef player) {
    group(skill, icons, player);
  }

  /**
   * Celebrates a group. The icons identify its members. Called on the player's thread.
   */
  default void group(Skill<?> skill, List<Id> icons, PlayerRef player) {
  }
}

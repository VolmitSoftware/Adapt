package art.arcane.adapt.api.fx;

import org.jetbrains.annotations.ApiStatus;

/**
 * What an effect is for, which decides who may turn it off. Every emit states one; emits that do not, through the
 * older overloads, count as {@link #AESTHETIC} with no causing player.
 * A {@code switch} over this enum needs a default branch: minor releases add constants.
 */
@ApiStatus.AvailableSince("1.0.0")
public enum FxKind {
  /**
   * Carries information a player needs: a ping, a marker, a range or area, the telegraph of a hit or hazard, a
   * targeting preview, a cooldown or charge cue, anything another player must see to play around it. Always drawn and
   * played; neither the server's aesthetic switches nor the causing player's preference touch it.
   */
  FUNCTIONAL,
  /**
   * Decoration: trails, sparkles, success bursts, auras, item-flight trails, celebration. Drawn only while the
   * server's aesthetic switches and the owner's particle and sound settings allow it, and the causing player has
   * aesthetic effects on; when any says no, nothing is sent to anyone.
   */
  AESTHETIC
}

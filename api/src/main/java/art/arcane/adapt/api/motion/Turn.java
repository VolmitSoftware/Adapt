package art.arcane.adapt.api.motion;

import org.jetbrains.annotations.ApiStatus;

/** A relative gravity turn, in the player's current frame and facing. */
@ApiStatus.Experimental
public enum Turn {
  /** A half turn: the ceiling becomes the floor. */
  FLIP,
  /** A quarter turn: the wall ahead becomes the floor. */
  AHEAD,
  BEHIND,
  LEFT,
  RIGHT
}

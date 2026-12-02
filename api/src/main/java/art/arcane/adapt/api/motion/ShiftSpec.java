package art.arcane.adapt.api.motion;

import org.jetbrains.annotations.ApiStatus;

/**
 * The rules of one gravity turn: the ease of camera and model in ticks, and how far away a solid face in the new down
 * direction may be. A {@code faceReach} of 0 needs no face.
 */
@ApiStatus.Experimental
public record ShiftSpec(int easeTicks, double faceReach) {
}

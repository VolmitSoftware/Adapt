package art.arcane.adapt.api.motion;

import org.jetbrains.annotations.ApiStatus;

/** Why Adapt's gravity turns were cleared. */
@ApiStatus.Experimental
public enum RestoreReason {
  HOME, BUDGET, DEATH, UNLEARNED, DISABLED, MOUNTED, SLEEPING, HELD, NO_FLOOR, WORLD_EDGE, DIMENSION, ADMIN
}

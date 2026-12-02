package art.arcane.adapt.api.motion;

import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.ApiStatus;

/** Hears a player's frame change, whoever turned it. */
@ApiStatus.Experimental
@FunctionalInterface
public interface GravityListener {
  void turned(PlayerRef player, Orientation from, Orientation to, boolean byAdapt);
}

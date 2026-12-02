package art.arcane.adapt.api.motion;

import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.ApiStatus;

/** Hears each kernel tick the server accepted. */
@ApiStatus.Experimental
@FunctionalInterface
public interface MotionListener {
  void acted(PlayerRef player, MotionResult result);
}

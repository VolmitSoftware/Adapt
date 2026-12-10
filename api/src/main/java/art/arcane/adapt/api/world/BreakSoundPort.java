package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.internal.Presentation;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.ApiStatus;

/**
 * Block-break sound for other players. Where {@link #available()} is false the call reports false and others hear
 * breaks as usual.
 */
@ApiStatus.Experimental
public interface BreakSoundPort {
  BreakSoundPort NONE = new BreakSoundPort() {
  };

  static BreakSoundPort current() {
    return Presentation.port(BreakSoundPort.class, Engine.port(BreakSoundPort.class, NONE));
  }

  default boolean available() {
    return false;
  }

  /** Others hear nothing when {@code breaker} breaks blocks for {@code ticks}; the breaker still hears their own. */
  default boolean silence(PlayerRef breaker, int ticks) {
    return false;
  }

  default void restore(PlayerRef breaker) {
  }
}

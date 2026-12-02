package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.List;

/**
 * Staged multi-block breaking: the client plays destroy-stage progress along an ordered block list while the server
 * breaks in the same order over a few ticks. Where {@link #available()} is false the call reports false and content
 * breaks everything in one tick as it does today.
 */
@ApiStatus.Experimental
public interface BreakWavePort {
  BreakWavePort NONE = new BreakWavePort() {
  };

  static BreakWavePort current() {
    return Engine.port(BreakWavePort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  default boolean start(PlayerRef breaker, List<BlockRef> ordered, BreakWaveSpec spec) {
    return false;
  }
}

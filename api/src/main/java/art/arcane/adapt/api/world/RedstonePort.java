package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;

/**
 * Real redstone signals from Adapt. A pulse the platform cannot give as a real signal reports false, always so where
 * {@link #available()} is false, and content edits block power states instead.
 */
@ApiStatus.Experimental
public interface RedstonePort {
  RedstonePort NONE = new RedstonePort() {
  };

  static RedstonePort current() {
    return Engine.port(RedstonePort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  /**
   * Powers {@code target} with a strong signal of {@code power} (1 to 15) for {@code ticks}, as a lever would. False when
   * this platform cannot signal from that block.
   */
  default boolean pulse(BlockRef target, int power, int ticks) {
    return false;
  }
}

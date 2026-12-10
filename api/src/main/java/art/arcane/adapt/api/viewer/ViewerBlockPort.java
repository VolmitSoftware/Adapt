package art.arcane.adapt.api.viewer;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.internal.Presentation;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.Collection;
import java.util.UUID;

/**
 * Registered blocks that only some players see; everyone else sees air and, if asked, passes through. Where
 * {@link #available()} is false the calls report false and content keeps its display entities.
 */
@ApiStatus.Experimental
public interface ViewerBlockPort {
  ViewerBlockPort NONE = new ViewerBlockPort() {
  };

  static ViewerBlockPort current() {
    return Presentation.port(ViewerBlockPort.class, Engine.port(ViewerBlockPort.class, NONE));
  }

  default boolean available() {
    return false;
  }

  /** Limits who sees the block to {@code viewers}, replacing an earlier set. */
  default boolean restrict(BlockRef block, Collection<UUID> viewers) {
    return false;
  }

  /**
   * Limits who sees the block to {@code viewers}; with {@code solidForOthers} false everyone else also walks through
   * it.
   */
  default boolean restrict(BlockRef block, Collection<UUID> viewers, boolean solidForOthers) {
    return false;
  }

  /** Shows the block to everyone again. */
  default void release(BlockRef block) {
  }
}

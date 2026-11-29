package art.arcane.adapt.api.internal;

import art.arcane.adapt.platform.menu.MenuHost;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;

/** The menu host a platform implements: what addons see, plus what only the engine may do. */
@ApiStatus.Internal
public interface HostMenus extends MenuHost {
  /** Closes every open Adapt menu, running their close callbacks. Called when the server stops. */
  void closeAll();

  /**
   * The plain chest window {@code block}'s container opens as: its row count and the title it opens under. Null when it
   * opens any other window, or none, or the platform cannot tell.
   */
  default ChestWindow chestWindow(BlockRef block) {
    return null;
  }

  /** A generic chest window of {@code rows} rows titled {@code title}. */
  record ChestWindow(int rows, String title) {
  }
}

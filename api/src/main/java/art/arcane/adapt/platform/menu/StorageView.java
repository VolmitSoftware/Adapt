package art.arcane.adapt.platform.menu;

import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.function.Consumer;

/**
 * A plain container window Adapt opens for one viewer. Unlike {@link ChestMenu}s, players move items in and out of
 * it freely and its clicks and drags are posted as ordinary inventory events. Owning-thread only.
 */
@ApiStatus.AvailableSince("1.0.0")
public interface StorageView {
  /** The player the window was opened for. */
  PlayerRef viewer();

  /** The window's own slots, raw slots {@code 0..size()-1} of its click events. */
  InventoryRef inventory();

  /** Slot count of the window. */
  int size();

  /** True while this window is the viewer's open container. */
  boolean isOpen();

  /** Closes the window for the viewer. */
  void close();

  /**
   * Replaces the skin a client that draws skins shows over this open window, as when it opened with
   * {@link MenuHost#openStorage(PlayerRef, String, int, MenuSkin, Consumer)}; nothing for a window opened plain or a
   * viewer whose client draws none.
   */
  @ApiStatus.AvailableSince("1.0.0")
  default void reskin(MenuSkin skin) {
  }
}

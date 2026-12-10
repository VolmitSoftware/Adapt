package art.arcane.adapt.platform.menu;

import art.arcane.adapt.platform.entity.CraftingStation;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.function.Consumer;

/** Opens chest menus. Menu clicks never reach {@code InventoryClickEvent} listeners. */
@ApiStatus.AvailableSince("1.0.0")
public interface MenuHost {
  /**
   * Opens the menu, replacing any menu the viewer has open. When the open Adapt menu has the same size and title,
   * it is re-rendered in place and its session is returned. Call on the viewer's owning thread.
   */
  MenuSession open(PlayerRef viewer, ChestMenu menu);

  /** The viewer's open Adapt menu, or null. */
  MenuSession current(PlayerRef viewer);

  /**
   * Opens an empty storage window of {@code size} slots (a multiple of 9 up to 54; 9 opens a 3x3 dispenser-style
   * window). {@code onClose} runs once when the window closes for any reason. Returns null when the platform refused
   * to open it. Call on the viewer's owning thread.
   */
  StorageView openStorage(PlayerRef viewer, String title, int size, Consumer<StorageView> onClose);

  /**
   * Opens a storage window as {@link #openStorage(PlayerRef, String, int, Consumer)} does, drawn with {@code skin} by
   * clients that can when the window is a chest of 2 to 6 rows ({@link MenuSkin#storage}) or, for 9 slots, a dispenser
   * ({@link MenuSkin#dispenserStorage}), and the skin lies on that window's grid. The skin only paints: the
   * slots, their items and every click stay the storage window's own. Null {@code skin} opens it plain.
   */
  @ApiStatus.AvailableSince("1.0.0")
  default StorageView openStorage(PlayerRef viewer, String title, int size, MenuSkin skin, Consumer<StorageView> onClose) {
    return openStorage(viewer, title, size, onClose);
  }

  /**
   * Opens {@code block}'s own container for the viewer from any distance, as {@link PlayerRef#openBlockInventory} does,
   * under {@code title}, dressed with {@code look} by clients that can (see {@link WindowLook}); null {@code look} opens
   * it plain. The block keeps its items and the window its slots and clicks. Returns the opened window's top inventory,
   * or null when nothing opened. Call where the block may be read.
   */
  @ApiStatus.AvailableSince("1.0.0")
  default InventoryRef openContainer(PlayerRef viewer, BlockRef block, String title, WindowLook look) {
    return viewer.openBlockInventory(block, title);
  }

  /**
   * Opens {@code station}'s window without its block under {@code title}, dressed with {@code look} by clients that can;
   * null {@code look} opens it plain. False when nothing opened. Call on the viewer's owning thread.
   */
  @ApiStatus.AvailableSince("1.0.0")
  default boolean openStation(PlayerRef viewer, CraftingStation station, String title, WindowLook look) {
    return viewer.openStation(station, title);
  }

  /**
   * Opens the same standalone station with the distance to its optional source block in the client's header.
   * Call on the viewer's owning thread.
   */
  @ApiStatus.AvailableSince("1.0.0")
  default boolean openStation(PlayerRef viewer, CraftingStation station, String title, WindowLook look, BlockRef source) {
    return openStation(viewer, station, title, look);
  }

  /**
   * Opens the viewer's ender chest under {@code title}, dressed with {@code look} by clients that can; null {@code look}
   * opens it plain. Returns the window's top inventory, or null when nothing opened. Call on the viewer's owning thread.
   */
  @ApiStatus.AvailableSince("1.0.0")
  default InventoryRef openEnderChest(PlayerRef viewer, String title, WindowLook look) {
    return viewer.openEnderChest(title);
  }

  /** The viewer's open storage window, or null when their open container is anything else. */
  StorageView currentStorage(PlayerRef viewer);

  /**
   * Whether the viewer's client draws skins, so a skinned storage window may hold more slots than it shows: its
   * trailing rows of {@link MenuSkin.Role#ABSENT} cells are left off the window as drawn.
   */
  @ApiStatus.AvailableSince("1.0.0")
  default boolean drawsSkins(PlayerRef viewer) {
    return false;
  }
}

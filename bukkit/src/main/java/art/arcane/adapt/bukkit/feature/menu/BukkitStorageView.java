package art.arcane.adapt.bukkit.feature.menu;

import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.bukkit.platform.InventoryBlocks;
import art.arcane.adapt.bukkit.platform.entity.BukkitInventoryRef;
import art.arcane.adapt.engine.version.Version;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.menu.StorageView;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * A plain Bukkit inventory, a dispenser's 3 by 3 grid for 9 slots, whose close is reported once through the callback.
 * The window is told apart from others by its inventory, never its holder: Spigot drops the holder of a dispenser.
 */
final class BukkitStorageView implements StorageView, InventoryHolder {
  private final PlayerRef viewer;
  private final Inventory inventory;
  private final Consumer<StorageView> onClose;
  private final AtomicBoolean closed = new AtomicBoolean();
  private final String title;
  private String shownTitle;

  /** {@code skin} is drawn by no client here; only its note shows, after {@code title}. */
  BukkitStorageView(PlayerRef viewer, String title, MenuSkin skin, int size, Consumer<StorageView> onClose) {
    this.viewer = Objects.requireNonNull(viewer, "viewer");
    this.onClose = onClose;
    this.title = title;
    this.shownTitle = skin == null ? title : skin.vanillaTitle(title);
    this.inventory = size == 9
        ? Bukkit.createInventory(this, InventoryType.DISPENSER, shownTitle)
        : Bukkit.createInventory(this, size, shownTitle);
    InventoryBlocks.window(inventory);
  }

  /**
   * Whether {@code top} is this window. Spigot opens a dispenser as a block entity menu whose view hands out a new
   * wrapper over the same container, and inventory equality compares containers, not wrappers.
   */
  boolean shows(Inventory top) {
    return inventory.equals(top);
  }

  /** Retitles the open window in place when the skin's note changed. */
  @Override
  public void reskin(MenuSkin skin) {
    String next = skin.vanillaTitle(title);
    Player player = BukkitRefs.player(viewer);
    if (!Version.SET_TITLE || next.equals(shownTitle) || player == null || !isOpen()) {
      return;
    }
    shownTitle = next;
    player.getOpenInventory().setTitle(next);
  }

  @Override
  public Inventory getInventory() {
    return inventory;
  }

  @Override
  public PlayerRef viewer() {
    return viewer;
  }

  @Override
  public InventoryRef inventory() {
    return new BukkitInventoryRef(inventory);
  }

  @Override
  public int size() {
    return inventory.getSize();
  }

  @Override
  public boolean isOpen() {
    Player player = BukkitRefs.player(viewer);
    return player != null && shows(player.getOpenInventory().getTopInventory());
  }

  /** Closes the window and reports the close here too: a disabled plugin's close listener no longer hears it. */
  @Override
  public void close() {
    Player player = BukkitRefs.player(viewer);
    if (isOpen()) {
      player.closeInventory();
      closed();
    }
  }

  void closed() {
    if (closed.compareAndSet(false, true) && onClose != null) {
      onClose.accept(this);
    }
  }
}

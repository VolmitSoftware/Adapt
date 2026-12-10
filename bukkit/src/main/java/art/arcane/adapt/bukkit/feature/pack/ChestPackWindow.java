package art.arcane.adapt.bukkit.feature.pack;

import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.pack.surface.CarriedCursor;
import art.arcane.adapt.pack.surface.SlotFrame;
import art.arcane.adapt.pack.surface.SurfaceSession;
import art.arcane.adapt.pack.surface.SurfaceWindow;
import art.arcane.adapt.pack.surface.TitleRun;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.util.common.compat.PaperApi;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Chest rows over the live player inventory. Paper opens them with a component title. Spigot opens them through Bukkit
 * and then updates the title of the same container when the native title path is available. Replacing a window keeps the
 * stack on the cursor. Clicks arrive through {@link PackWindowListener}.
 */
final class ChestPackWindow implements SurfaceWindow, InventoryHolder {
  private final BukkitPackWindows windows;
  private final Player viewer;
  private final boolean freePlayerInventory;
  private final Inventory inventory;
  private volatile SurfaceSession owner;
  private boolean retired;

  private ChestPackWindow(BukkitPackWindows windows, Player viewer, ChestMenu menu, List<TitleRun> title, SurfaceSession owner) {
    this.windows = windows;
    this.viewer = viewer;
    this.freePlayerInventory = menu.freePlayerInventory();
    this.owner = owner;
    this.inventory = PaperApi.isPaper()
        ? PaperPackText.chest(this, menu.size(), PackTitles.component(title))
        : Bukkit.createInventory(this, menu.size(), PackTitles.plain(title));
  }

  /** Opens the window, or returns null when the open was refused. */
  static ChestPackWindow open(BukkitPackWindows windows, Player viewer, ChestMenu menu, List<TitleRun> title, Map<Integer, SlotFrame.Shown> frame,
                              SurfaceSession owner) {
    ChestPackWindow window = new ChestPackWindow(windows, viewer, menu, title, owner);
    for (Map.Entry<Integer, SlotFrame.Shown> entry : frame.entrySet()) {
      if (entry.getKey() < menu.size()) {
        window.set(entry.getKey(), entry.getValue());
      }
    }
    boolean replacing = viewer.getOpenInventory().getTopInventory().getHolder() instanceof ChestPackWindow;
    BooleanSupplier show = () -> {
      InventoryView view = viewer.openInventory(window.inventory);
      return view != null && window.isOpen();
    };
    boolean opened = replacing ? CarriedCursor.carry(new Hand(viewer), show) : show.getAsBoolean();
    if (opened && !PaperApi.isPaper()) {
      windows.retitle(BukkitRefs.player(viewer), title);
    }
    return opened ? window : null;
  }

  /** The viewer's cursor and inventory, for carrying the cursor's stack into a replacing window. */
  private record Hand(Player viewer) implements CarriedCursor.Hand<ItemStack> {
    @Override
    public ItemStack take() {
      ItemStack carried = viewer.getItemOnCursor();
      if (carried == null || carried.getType().isAir()) {
        return null;
      }
      viewer.setItemOnCursor(null);
      return carried;
    }

    @Override
    public void put(ItemStack item) {
      viewer.setItemOnCursor(item);
    }

    @Override
    public void stow(ItemStack item) {
      for (ItemStack left : viewer.getInventory().addItem(item).values()) {
        viewer.getWorld().dropItemNaturally(viewer.getLocation(), left);
      }
    }
  }

  /** True when this window belongs to {@code windows}, so each installed listener handles its own windows only. */
  boolean ownedBy(BukkitPackWindows listening) {
    return windows == listening;
  }

  boolean freePlayerInventory() {
    return freePlayerInventory;
  }

  void clicked(int windowSlot, ClickKind kind) {
    if (!retired) {
      owner.clicked(this, windowSlot, kind);
    }
  }

  void shifted(int inventorySlot) {
    if (!retired) {
      owner.shifted(this, inventorySlot);
    }
  }

  void closedByViewer() {
    if (!retired) {
      retired = true;
      owner.closed(this);
    }
  }

  @Override
  public Inventory getInventory() {
    return inventory;
  }

  @Override
  public boolean canvas() {
    return false;
  }

  @Override
  public int rows() {
    return inventory.getSize() / ChestMenu.COLUMNS;
  }

  @Override
  public boolean isOpen() {
    return !retired && showing();
  }

  private boolean showing() {
    return viewer.isOnline() && viewer.getOpenInventory().getTopInventory().getHolder() == this;
  }

  @Override
  public void owner(SurfaceSession session) {
    owner = session;
  }

  @Override
  public void set(int windowSlot, SlotFrame.Shown shown) {
    if (windowSlot < inventory.getSize()) {
      inventory.setItem(windowSlot, shown == null ? null : PackItems.chest(shown.icon(), shown.look()));
    }
  }

  @Override
  public void flush() {
  }

  @Override
  public boolean retitlesInPlace() {
    return false;
  }

  @Override
  public void retitle(List<TitleRun> title) {
    throw new UnsupportedOperationException("chest pack windows reopen for a new title");
  }

  @Override
  public void retire(boolean restoreInventory) {
    retired = true;
  }

  @Override
  public void close() {
    if (showing()) {
      viewer.closeInventory();
    }
  }
}

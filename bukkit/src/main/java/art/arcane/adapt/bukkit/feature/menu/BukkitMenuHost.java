package art.arcane.adapt.bukkit.feature.menu;

import art.arcane.adapt.bukkit.platform.BukkitText;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.InventoryShift;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.menu.StorageView;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.volmlib.util.inventorygui.Window;
import org.bukkit.Material;
import org.bukkit.block.Barrel;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.Dispenser;
import org.bukkit.block.Dropper;
import org.bukkit.block.Hopper;
import org.bukkit.block.ShulkerBox;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Adapt chest menus rendered through VolmLib inventorygui windows, like the plugin's own GUIs. */
public final class BukkitMenuHost implements HostMenus {
  private final JavaPlugin plugin;
  private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
  private final Map<UUID, BukkitStorageView> storages = new ConcurrentHashMap<>();
  private final AtomicBoolean storageListening = new AtomicBoolean();

  public BukkitMenuHost(JavaPlugin plugin) {
    this.plugin = Objects.requireNonNull(plugin, "plugin");
  }

  @Override
  public MenuSession open(PlayerRef viewer, ChestMenu menu) {
    Player player = BukkitRefs.player(viewer);
    Session existing = sessions.get(player.getUniqueId());
    if (existing != null && existing.isOpen() && existing.menu.size() == menu.size() && existing.menu.title().equals(menu.title())) {
      existing.update(menu);
      return existing;
    }
    Session session = new Session(viewer, player.getUniqueId(), menu);
    session.openWindow(player);
    return session;
  }

  @Override
  public MenuSession current(PlayerRef viewer) {
    Session session = sessions.get(viewer.uuid());
    return session != null && session.isOpen() ? session : null;
  }

  @Override
  public StorageView openStorage(PlayerRef viewer, String title, int size, Consumer<StorageView> onClose) {
    return openStorage(viewer, title, size, null, onClose);
  }

  /** Opens the window plain: these clients draw no skin, so the title carries the skin's note. */
  @Override
  public StorageView openStorage(PlayerRef viewer, String title, int size, MenuSkin skin, Consumer<StorageView> onClose) {
    if (storageListening.compareAndSet(false, true)) {
      plugin.getServer().getPluginManager().registerEvents(new StorageCloses(), plugin);
    }
    Player player = BukkitRefs.player(viewer);
    BukkitStorageView view = new BukkitStorageView(viewer, title, skin, size, (StorageView closed) -> {
      storages.remove(viewer.uuid(), closed);
      if (onClose != null) {
        onClose.accept(closed);
      }
    });
    if (player.openInventory(view.getInventory()) == null) {
      return null;
    }
    storages.put(viewer.uuid(), view);
    return view;
  }

  @Override
  public ContainerWindow containerWindow(BlockRef block) {
    Block target = BukkitRefs.block(block);
    if (target.getType() == Material.ENCHANTING_TABLE) {
      return ContainerWindow.STATION;
    }
    BlockState state = target.getState();
    if (state instanceof Chest || state instanceof Barrel || state instanceof ShulkerBox) {
      return ContainerWindow.chest(((InventoryHolder) state).getInventory().getSize() / ChestMenu.COLUMNS);
    }
    if (state instanceof Dispenser || state instanceof Dropper) {
      return ContainerWindow.DISPENSER;
    }
    if (state instanceof Hopper) {
      return ContainerWindow.HOPPER;
    }
    return state instanceof InventoryHolder ? ContainerWindow.STATION : null;
  }

  @Override
  public StorageView currentStorage(PlayerRef viewer) {
    Player player = BukkitRefs.player(viewer);
    return player == null ? null : storage(player.getUniqueId(), player.getOpenInventory().getTopInventory());
  }

  /**
   * The viewer's storage window when {@code top} is it. Clicks and drags find their window through
   * {@link #currentStorage} and closes through {@link StorageCloses}, both by this match, on Paper and Spigot alike.
   */
  private BukkitStorageView storage(UUID viewer, Inventory top) {
    BukkitStorageView view = storages.get(viewer);
    return view != null && view.shows(top) ? view : null;
  }

  @Override
  public void closeAll() {
    for (Session session : new ArrayList<>(sessions.values())) {
      session.close();
    }
    sessions.clear();
    for (BukkitStorageView view : new ArrayList<>(storages.values())) {
      view.close();
    }
    storages.clear();
  }

  /** Routes a click to the button in that slot of the session's current menu. Display-only and empty slots ignore it. */
  static void dispatch(MenuSession session, int slot, ClickKind kind) {
    MenuButton button = session.menu().button(slot);
    if (button == null || !button.clickable()) {
      return;
    }
    button.action().click(new MenuClick(session.viewer(), session, slot, kind));
  }

  /** Routes a shift-click on {@code slot} of the viewer's own inventory to the session's current menu, when it takes them. */
  static void shifted(MenuSession session, int slot) {
    InventoryShift handler = session.menu().inventoryShift();
    if (handler != null && slot >= 0) {
      handler.shifted(session, slot);
    }
  }

  final class StorageCloses implements Listener {
    @EventHandler(priority = EventPriority.MONITOR)
    public void on(InventoryCloseEvent event) {
      BukkitStorageView view = storage(event.getPlayer().getUniqueId(), event.getInventory());
      if (view != null) {
        view.closed();
      }
    }
  }

  private final class Session implements MenuSession {
    private final PlayerRef viewer;
    private final UUID owner;
    private ChestMenu menu;
    private MenuWindow window;

    private Session(PlayerRef viewer, UUID owner, ChestMenu menu) {
      this.viewer = viewer;
      this.owner = owner;
      this.menu = menu;
    }

    private void openWindow(Player player) {
      MenuWindow created = new MenuWindow(plugin, player, menu, this::clicked, this::shifted, BukkitText.legacy(Objects.requireNonNullElse(menu.title(), "")));
      created.onClosed((Window closed) -> closed(created));
      created.render(menu);
      window = created;
      sessions.put(owner, this);
      created.open();
      created.opened();
    }

    private void clicked(MenuWindow clicked, int slot, ClickKind kind) {
      if (clicked == window) {
        dispatch(this, slot, kind);
      }
    }

    private void shifted(MenuWindow clicked, int slot) {
      if (clicked == window) {
        BukkitMenuHost.shifted(this, slot);
      }
    }

    private void closed(MenuWindow closed) {
      closed.closed();
      if (closed != window) {
        return;
      }
      window = null;
      finish();
    }

    private void finish() {
      sessions.remove(owner, this);
      Consumer<MenuSession> callback = menu.onClose();
      if (callback != null) {
        callback.accept(this);
      }
    }

    @Override
    public PlayerRef viewer() {
      return viewer;
    }

    @Override
    public ChestMenu menu() {
      return menu;
    }

    @Override
    public boolean isOpen() {
      return window != null && window.isVisible() && sessions.get(owner) == this;
    }

    @Override
    public void update(ChestMenu next) {
      boolean reopen = next.size() != menu.size() || !next.title().equals(menu.title());
      menu = next;
      if (!isOpen()) {
        return;
      }
      if (reopen) {
        MenuWindow previous = window;
        openWindow(previous.getViewer());
        return;
      }
      window.render(next);
    }

    @Override
    public void close() {
      if (!isOpen()) {
        return;
      }
      MenuWindow open = window;
      window = null;
      open.close();
      open.closed();
      finish();
    }
  }
}

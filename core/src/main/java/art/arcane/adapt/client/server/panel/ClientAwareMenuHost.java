package art.arcane.adapt.client.server.panel;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.client.skin.SkinPlan;
import art.arcane.adapt.platform.entity.CraftingStation;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.menu.StorageView;
import art.arcane.adapt.platform.menu.WindowLook;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Wraps the platform's {@link HostMenus}. Viewers whose client negotiated the panel capability get chest menus as
 * native panels; everyone else goes straight to the delegate. Storage windows and menus with
 * {@link ChestMenu#freePlayerInventory()} always use the delegate: they hold real items or take them from the cursor,
 * and a panel shows neither the player's inventory nor a cursor. A menu with a {@code MenuSkin} opens as a real chest
 * for viewers whose client negotiated skins, which draw the skin over it ({@link SkinnedChests}); so does a skinned
 * storage window that opens as a plain chest or dispenser, whose skin frame goes out just before the delegate opens it
 * unskinned; such a storage window is handed out as a {@link SkinnedStorage}, which takes later skins. A dressed block
 * container, station or ender chest opens through the delegate undressed for those viewers, after the skin of its chest,
 * dispenser or hopper grid; every dressed window then gets the kit's {@link HudWidgets#MENU_HEADER}. Inbound panel and
 * skin frames go to {@link #panels()}.
 */
public final class ClientAwareMenuHost implements HostMenus {
  private static final int ENDER_CHEST_ROWS = 3;
  private final HostMenus delegate;
  private final PanelLink link;
  private final PanelSessions panels;
  private final SkinnedChests skins;
  private final Map<UUID, SkinnedStorage> storages = new ConcurrentHashMap<>();

  public ClientAwareMenuHost(HostMenus delegate, PanelLink link) {
    this(delegate, link, ViewerExecutor.tasks());
  }

  public ClientAwareMenuHost(HostMenus delegate, PanelLink link, ViewerExecutor executor) {
    this.delegate = Objects.requireNonNull(delegate, "delegate");
    this.link = Objects.requireNonNull(link, "link");
    this.skins = new SkinnedChests(delegate, link, executor);
    this.panels = new PanelSessions(delegate, link, executor, skins);
  }

  public PanelFrameHandler panels() {
    return panels;
  }

  @Override
  public MenuSession open(PlayerRef viewer, ChestMenu menu) {
    if (skins.capable(viewer, menu)) {
      panels.closeNative(viewer);
      panels.release(viewer);
      return skins.open(viewer, menu);
    }
    if (panels.capable(viewer)) {
      if (!menu.freePlayerInventory()) {
        closeStorage(viewer);
        return panels.open(viewer, menu);
      }
      panels.closeNative(viewer);
    }
    panels.release(viewer);
    return delegate.open(viewer, menu);
  }

  /**
   * A panel draws over the client's screen without closing the server's window, so an open storage window is closed
   * first: left open, it would keep its store's items out of their backing until the viewer next opened a container.
   */
  private void closeStorage(PlayerRef viewer) {
    StorageView storage = delegate.currentStorage(viewer);
    if (storage != null) {
      storage.close();
    }
  }

  @Override
  public MenuSession current(PlayerRef viewer) {
    MenuSession panel = panels.current(viewer);
    if (panel != null) {
      return panel;
    }
    MenuSession skinned = skins.current(viewer);
    return skinned != null ? skinned : delegate.current(viewer);
  }

  @Override
  public void closeAll() {
    panels.closeAll();
    skins.closeAll();
    delegate.closeAll();
  }

  @Override
  public StorageView openStorage(PlayerRef viewer, String title, int size, Consumer<StorageView> onClose) {
    panels.closeNative(viewer);
    return delegate.openStorage(viewer, title, size, onClose);
  }

  @Override
  public StorageView openStorage(PlayerRef viewer, String title, int size, MenuSkin skin, Consumer<StorageView> onClose) {
    panels.closeNative(viewer);
    SkinPlan.Window window = SkinPlan.Window.storage(size);
    if (skin != null && window != null && window.fits(skin) && link.skins(viewer.uuid())) {
      SkinnedStorage storage = new SkinnedStorage(skins, viewer, skins.announce(viewer, window.rows(), skin), window.rows(), skin);
      StorageView opened = delegate.openStorage(viewer, title, size, null, (StorageView closed) -> {
        storages.remove(viewer.uuid(), storage);
        if (onClose != null) {
          onClose.accept(storage.wraps(closed) ? storage : closed);
        }
      });
      if (opened == null) {
        return null;
      }
      storage.bind(opened);
      storages.put(viewer.uuid(), storage);
      return storage;
    }
    return delegate.openStorage(viewer, title, size, skin, onClose);
  }

  @Override
  public boolean drawsSkins(PlayerRef viewer) {
    return link.skins(viewer.uuid());
  }

  @Override
  public InventoryRef openContainer(PlayerRef viewer, BlockRef block, String title, WindowLook look) {
    panels.closeNative(viewer);
    ContainerWindow window = look == null ? null : delegate.containerWindow(block);
    boolean drawn = look != null && link.skins(viewer.uuid());
    if (drawn && window != null) {
      announce(viewer, SkinPlan.Window.of(window), look);
    }
    InventoryRef opened = delegate.openContainer(viewer, block, title, drawn ? null : look);
    if (opened != null && look != null) {
      header(viewer, look, distance(viewer, block));
    }
    return opened;
  }

  @Override
  public boolean openStation(PlayerRef viewer, CraftingStation station, String title, WindowLook look) {
    return openStation(viewer, station, title, look, null);
  }

  @Override
  public boolean openStation(PlayerRef viewer, CraftingStation station, String title, WindowLook look, BlockRef source) {
    panels.closeNative(viewer);
    boolean drawn = look != null && link.skins(viewer.uuid());
    boolean opened = delegate.openStation(viewer, station, title, drawn ? null : look, source);
    if (opened && look != null) {
      header(viewer, look, distance(viewer, source));
    }
    return opened;
  }

  @Override
  public InventoryRef openEnderChest(PlayerRef viewer, String title, WindowLook look) {
    panels.closeNative(viewer);
    boolean drawn = look != null && link.skins(viewer.uuid());
    if (drawn) {
      announce(viewer, SkinPlan.Window.chest(ENDER_CHEST_ROWS), look);
    }
    InventoryRef opened = delegate.openEnderChest(viewer, title, drawn ? null : look);
    if (opened != null && look != null) {
      header(viewer, look, 0D);
    }
    return opened;
  }

  /** Sends {@code look}'s skin for a grid window about to open; a station window has none, only its header. */
  private void announce(PlayerRef viewer, SkinPlan.Window window, WindowLook look) {
    if (window.shape() != Shape.STATION) {
      skins.announce(viewer, window.rows(), window.skin(look.id(), look.kit()));
    }
  }

  private static double distance(PlayerRef viewer, BlockRef source) {
    if (source == null) {
      return 0D;
    }
    Loc from = viewer.location();
    Loc to = source.center();
    return from.sameWorld(to) ? from.distance(to) : 0D;
  }

  /** The kit header over the window just opened: its icon and, for a block opened from afar, how far away it is. */
  private static void header(PlayerRef viewer, WindowLook look, double distance) {
    FxArgs args = FxArgs.builder().id(HudWidgets.ICON_ID, look.icon()).text(HudWidgets.KIT, look.kit())
        .number(HudWidgets.VALUE, distance).build();
    ScreenPort.current().hud(viewer, HudWidgets.MENU_HEADER, args);
  }

  @Override
  public ContainerWindow containerWindow(BlockRef block) {
    return delegate.containerWindow(block);
  }

  @Override
  public StorageView currentStorage(PlayerRef viewer) {
    StorageView current = delegate.currentStorage(viewer);
    SkinnedStorage skinned = storages.get(viewer.uuid());
    return skinned != null && current != null && skinned.wraps(current) ? skinned : current;
  }
}

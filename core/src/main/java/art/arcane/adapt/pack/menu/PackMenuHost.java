package art.arcane.adapt.pack.menu;

import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.client.skin.SkinPlan;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.pack.PackResources;
import art.arcane.adapt.pack.link.PackAudience;
import art.arcane.adapt.pack.screen.PackPanelPage;
import art.arcane.adapt.pack.screen.PackScreens;
import art.arcane.adapt.pack.surface.PackSession;
import art.arcane.adapt.pack.surface.PackSurface;
import art.arcane.adapt.pack.surface.PackWindows;
import art.arcane.adapt.pack.surface.TitleRun;
import art.arcane.adapt.platform.entity.CraftingStation;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.menu.StorageView;
import art.arcane.adapt.platform.menu.WindowLook;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Sits between {@code ClientAwareMenuHost} and the platform host. Viewers with the pack loaded get every chest menu
 * through {@link PackWindows}: a skinned one as its {@link SkinPage}, lists and forms on their kit's
 * {@link PackPanelPage}, the rest in the {@link LedgerSkin}, all in the viewer's tone; pack screens open their own pages
 * through {@link #openPage}. Everyone else goes to the delegate unchanged. Storage windows, block containers, stations
 * and the ender chest always open through the delegate; a skinned or dressed one is then retitled with its
 * {@link SkinPage} for book viewers (the page over a chest, dispenser or hopper grid, the kit header over a station), so
 * its slots, items and clicks stay the delegate's. Asks the windows'
 * {@link art.arcane.adapt.pack.surface.PackSupport} before every page is laid out.
 */
public final class PackMenuHost implements HostMenus {
  private static final int ENDER_CHEST_ROWS = 3;
  private final HostMenus delegate;
  private final PackWindows windows;
  private final PackAudience audience;
  private final Supplier<PackResources> resources;
  private final Map<UUID, Open> open = new ConcurrentHashMap<>();
  private final Map<UUID, DressedStorage> storages = new ConcurrentHashMap<>();

  public PackMenuHost(HostMenus delegate, PackWindows windows, PackAudience audience, Supplier<PackResources> resources) {
    this.delegate = Objects.requireNonNull(delegate, "delegate");
    this.windows = Objects.requireNonNull(windows, "windows");
    this.audience = Objects.requireNonNull(audience, "audience");
    this.resources = Objects.requireNonNull(resources, "resources");
  }

  /** True when {@code viewer} sees book menus now: the pack is loaded for them and the renderer has its resources. */
  public boolean book(PlayerRef viewer) {
    return viewer != null && audience.book(viewer) && resources.get() != null;
  }

  /** The resources pages are composed with, or null while the pack is not ready. */
  public PackResources resources() {
    return resources.get();
  }

  /** True when a window for {@code viewer} can take over the player slots. */
  public boolean lowerSlots(PlayerRef viewer) {
    return windows.support(viewer).lowerSlots();
  }

  @Override
  public MenuSession open(PlayerRef viewer, ChestMenu menu) {
    PackResources loaded = resources.get();
    if (viewer == null || loaded == null || !audience.book(viewer)) {
      open.remove(key(viewer));
      return delegate.open(viewer, menu);
    }
    SkinnedSession session = new SkinnedSession(viewer, menu);
    LedgerSkin.Skinned skinned = session.skin(loaded);
    session.window = track(viewer, session, windows.open(viewer, skinned.menu(), skinned.surface()));
    return session;
  }

  /**
   * Opens a pack page as it is, replacing whatever the viewer has open. The menu's close callback receives the
   * returned session.
   */
  public PackSession openPage(PlayerRef viewer, ChestMenu menu, PackSurface surface) {
    PackSession session = windows.open(viewer, tracked(viewer, menu), surface);
    track(viewer, session, session);
    return session;
  }

  /** Shows a pack page in the viewer's open pack window in place; false when none is open. */
  public boolean updatePage(PlayerRef viewer, ChestMenu menu, PackSurface surface) {
    PackSession session = window(viewer);
    if (session == null) {
      return false;
    }
    track(viewer, session, session);
    session.update(tracked(viewer, menu), surface);
    return true;
  }

  private ChestMenu tracked(PlayerRef viewer, ChestMenu menu) {
    Consumer<MenuSession> onClose = menu.onClose();
    return menu.toBuilder().onClose((MenuSession session) -> {
      untrack(viewer, session);
      if (onClose != null) {
        onClose.accept(session);
      }
    }).build();
  }

  /** The viewer's open pack page or skinned menu window, or null. */
  public PackSession window(PlayerRef viewer) {
    Open current = open.get(key(viewer));
    return current == null || !current.window().isOpen() ? null : current.window();
  }

  @Override
  public MenuSession current(PlayerRef viewer) {
    Open current = open.get(key(viewer));
    if (current != null && current.window().isOpen()) {
      return current.exposed();
    }
    return delegate.current(viewer);
  }

  @Override
  public void closeAll() {
    List<Open> sessions = new ArrayList<>(open.values());
    open.clear();
    for (Open session : sessions) {
      if (session.window().isOpen()) {
        session.window().close();
      }
    }
    delegate.closeAll();
  }

  @Override
  public StorageView openStorage(PlayerRef viewer, String title, int size, Consumer<StorageView> onClose) {
    open.remove(key(viewer));
    return delegate.openStorage(viewer, title, size, onClose);
  }

  /**
   * A skinned window is handed out as a {@link DressedStorage}, so a later skin redraws the page for book viewers and
   * reaches the delegate's window for everyone else.
   */
  @Override
  public StorageView openStorage(PlayerRef viewer, String title, int size, MenuSkin skin, Consumer<StorageView> onClose) {
    open.remove(key(viewer));
    SkinPlan.Window window = SkinPlan.Window.storage(size);
    if (skin == null || window == null || !window.fits(skin)) {
      return delegate.openStorage(viewer, title, size, skin, onClose);
    }
    boolean book = book(viewer);
    DressedStorage dressed = new DressedStorage(viewer, title, window, book, skin);
    StorageView view = delegate.openStorage(viewer, title, size, book ? null : skin, (StorageView closed) -> {
      storages.remove(key(viewer), dressed);
      if (onClose != null) {
        onClose.accept(dressed.wraps(closed) ? dressed : closed);
      }
    });
    if (view == null) {
      return null;
    }
    dressed.bind(view);
    storages.put(key(viewer), dressed);
    if (book) {
      dress(viewer, skin, window, title);
    }
    return dressed;
  }

  @Override
  public InventoryRef openContainer(PlayerRef viewer, BlockRef block, String title, WindowLook look) {
    ContainerWindow window = look != null && book(viewer) ? delegate.containerWindow(block) : null;
    open.remove(key(viewer));
    InventoryRef opened = delegate.openContainer(viewer, block, title, null);
    if (opened != null && window != null) {
      dress(viewer, look, SkinPlan.Window.of(window), title);
    }
    return opened;
  }

  @Override
  public boolean openStation(PlayerRef viewer, CraftingStation station, String title, WindowLook look) {
    open.remove(key(viewer));
    boolean opened = delegate.openStation(viewer, station, title, null);
    if (opened && look != null) {
      dress(viewer, look, SkinPlan.Window.STATION, title);
    }
    return opened;
  }

  @Override
  public InventoryRef openEnderChest(PlayerRef viewer, String title, WindowLook look) {
    open.remove(key(viewer));
    InventoryRef opened = delegate.openEnderChest(viewer, title, null);
    if (opened != null && look != null) {
      dress(viewer, look, SkinPlan.Window.chest(ENDER_CHEST_ROWS), title);
    }
    return opened;
  }

  @Override
  public ContainerWindow containerWindow(BlockRef block) {
    return delegate.containerWindow(block);
  }

  private void dress(PlayerRef viewer, WindowLook look, SkinPlan.Window window, String title) {
    dress(viewer, window.skin(look.id(), look.kit()), window, title);
  }

  /** Retitles the viewer's open window with {@code skin}'s page or header in their tone, when they see book menus. */
  private void dress(PlayerRef viewer, MenuSkin skin, SkinPlan.Window window, String title) {
    PackResources loaded = resources.get();
    if (loaded == null || !audience.book(viewer)) {
      return;
    }
    List<TitleRun> runs;
    try (PageTone.Scope tone = PageTone.open(PackScreens.tone(viewer))) {
      runs = SkinPage.title(loaded, skin, window, title);
    }
    windows.retitle(viewer, runs);
  }

  @Override
  public StorageView currentStorage(PlayerRef viewer) {
    StorageView current = delegate.currentStorage(viewer);
    DressedStorage dressed = storages.get(key(viewer));
    return dressed != null && current != null && dressed.wraps(current) ? dressed : current;
  }

  private PackSession track(PlayerRef viewer, MenuSession exposed, PackSession window) {
    open.put(key(viewer), new Open(exposed, window));
    return window;
  }

  private void untrack(PlayerRef viewer, MenuSession closing) {
    open.computeIfPresent(key(viewer), (UUID id, Open current) ->
        current.exposed() == closing || current.window() == closing ? null : current);
  }

  private Consumer<MenuSession> closer(PlayerRef viewer, ChestMenu menu) {
    return (MenuSession exposed) -> {
      untrack(viewer, exposed);
      if (menu.onClose() != null) {
        menu.onClose().accept(exposed);
      }
    };
  }

  /** A skinned menu as its {@link SkinPage}, any other in the {@link LedgerSkin}. */
  private static LedgerSkin.Skinned dressed(ChestMenu menu, PackResources loaded, MenuSession exposed, Consumer<MenuSession> closed) {
    return menu.skin() != null ? SkinPage.skin(menu, loaded, exposed, closed) : LedgerSkin.skin(menu, loaded, exposed, closed);
  }

  private static UUID key(PlayerRef viewer) {
    return viewer == null ? new UUID(0L, 0L) : viewer.uuid();
  }

  private record Open(MenuSession exposed, PackSession window) {
  }

  /** A skinned storage window: the delegate's window in every respect but {@link #reskin}. */
  private final class DressedStorage implements StorageView {
    private final PlayerRef viewer;
    private final String title;
    private final SkinPlan.Window shape;
    private final boolean book;
    private MenuSkin shown;
    private StorageView window;

    private DressedStorage(PlayerRef viewer, String title, SkinPlan.Window shape, boolean book, MenuSkin shown) {
      this.viewer = viewer;
      this.title = title;
      this.shape = shape;
      this.book = book;
      this.shown = shown;
    }

    void bind(StorageView opened) {
      window = Objects.requireNonNull(opened, "opened");
    }

    boolean wraps(StorageView view) {
      return window == view;
    }

    @Override
    public PlayerRef viewer() {
      return viewer;
    }

    @Override
    public InventoryRef inventory() {
      return window.inventory();
    }

    @Override
    public int size() {
      return window.size();
    }

    @Override
    public boolean isOpen() {
      return window.isOpen();
    }

    @Override
    public void close() {
      window.close();
    }

    @Override
    public void reskin(MenuSkin skin) {
      Objects.requireNonNull(skin, "skin");
      if (skin.equals(shown) || !window.isOpen() || !shape.fits(skin)) {
        return;
      }
      shown = skin;
      if (book) {
        dress(viewer, skin, shape, title);
      } else {
        window.reskin(skin);
      }
    }
  }

  /** The session callers of {@link #open} hold: updates are skinned again before they reach the window. */
  private final class SkinnedSession implements MenuSession {
    private final PlayerRef viewer;
    private ChestMenu menu;
    private PackSession window;
    private int leaf;

    private SkinnedSession(PlayerRef viewer, ChestMenu menu) {
      this.viewer = viewer;
      this.menu = menu;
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
      return window != null && window.isOpen();
    }

    @Override
    public void update(ChestMenu next) {
      PackResources loaded = resources.get();
      if (!isOpen() || loaded == null) {
        return;
      }
      if (!next.title().equals(menu.title())) {
        leaf = 0;
      }
      menu = next;
      LedgerSkin.Skinned skinned = skin(loaded);
      window.update(skinned.menu(), skinned.surface());
    }

    /**
     * The menu as the viewer's pack draws it, in their tone: a list or form on its kit's panel page at the leaf turned to,
     * anything else in the ledger.
     */
    private LedgerSkin.Skinned skin(PackResources loaded) {
      try (PageTone.Scope tone = PageTone.open(PackScreens.tone(viewer))) {
        if (menu.skin() != null || !PackPanelPage.applies(menu)) {
          return dressed(menu, loaded, this, closer(viewer, menu));
        }
        PlayerInventoryRef inventory = viewer.inventory();
        PackPanelPage.Shown shown = PackPanelPage.render(loaded, menu, leaf, lowerSlots(viewer),
            inventory == null ? -1 : inventory.heldSlot(), this, this::turn);
        leaf = Math.min(leaf, shown.leaves() - 1);
        ChestMenu page = shown.page().menu().toBuilder().onClose((MenuSession closing) -> closer(viewer, menu).accept(this)).build();
        return new LedgerSkin.Skinned(page, shown.page().surface());
      }
    }

    private void turn(int target) {
      PackResources loaded = resources.get();
      if (!isOpen() || loaded == null) {
        return;
      }
      leaf = Math.max(0, target);
      LedgerSkin.Skinned skinned = skin(loaded);
      window.update(skinned.menu(), skinned.surface());
    }

    @Override
    public void close() {
      if (window != null) {
        window.close();
      }
    }
  }
}

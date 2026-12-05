package art.arcane.adapt.client.server.panel;

import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.client.skin.SkinPlan;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.menu.StorageView;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.IntFunction;

/**
 * Wraps the platform's {@link HostMenus}. Viewers whose client negotiated the panel capability get chest menus as
 * native panels; everyone else goes straight to the delegate. Storage windows and menus with
 * {@link ChestMenu#freePlayerInventory()} always use the delegate: they hold real items or take them from the cursor,
 * and a panel shows neither the player's inventory nor a cursor. A menu with a {@code MenuSkin} opens as a real chest
 * for viewers whose client negotiated skins, which draw the skin over it ({@link SkinnedChests}); so does a skinned
 * storage window or block container that opens as a plain chest or dispenser, whose skin frame goes out just before the delegate
 * opens it unskinned; such a storage window is handed out as a {@link SkinnedStorage}, which takes later skins. Inbound
 * panel and skin frames go to {@link #panels()}.
 */
public final class ClientAwareMenuHost implements HostMenus {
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
        return panels.open(viewer, menu);
      }
      panels.closeNative(viewer);
    }
    panels.release(viewer);
    return delegate.open(viewer, menu);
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
  public InventoryRef openContainer(PlayerRef viewer, BlockRef block, IntFunction<MenuSkin> skin) {
    panels.closeNative(viewer);
    if (skin != null && link.skins(viewer.uuid())) {
      ChestWindow window = delegate.chestWindow(block);
      if (window != null) {
        skins.announce(viewer, window.rows(), skin.apply(window.rows()));
        return delegate.openContainer(viewer, block, null);
      }
    }
    return delegate.openContainer(viewer, block, skin);
  }

  @Override
  public ChestWindow chestWindow(BlockRef block) {
    return delegate.chestWindow(block);
  }

  @Override
  public StorageView currentStorage(PlayerRef viewer) {
    StorageView current = delegate.currentStorage(viewer);
    SkinnedStorage skinned = storages.get(viewer.uuid());
    return skinned != null && current != null && skinned.wraps(current) ? skinned : current;
  }
}

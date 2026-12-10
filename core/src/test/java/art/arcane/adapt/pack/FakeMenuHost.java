package art.arcane.adapt.pack;

import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.platform.entity.CraftingStation;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.menu.StorageView;
import art.arcane.adapt.platform.menu.WindowLook;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** The platform chest host stand-in: records what it was asked to open. */
public final class FakeMenuHost implements HostMenus {
  public final List<ChestMenu> opened = new ArrayList<>();
  public final List<String> storage = new ArrayList<>();
  /** The slot count of every storage window opened, in order: 9 opens the platform's dispenser window. */
  public final List<Integer> storageSizes = new ArrayList<>();
  /** Skins handed to the platform with storage windows and containers; null where a client draws the skin itself. */
  public final List<Object> platformSkins = new ArrayList<>();
  public final List<BlockRef> containers = new ArrayList<>();
  public final List<CraftingStation> stations = new ArrayList<>();
  /** The title of every station, block container and ender chest opened, in order. */
  public final List<String> titles = new ArrayList<>();
  public ContainerWindow containerWindow;
  public StorageView storageView;
  /** The close callback of the last storage window opened. */
  public Consumer<StorageView> storageClose;
  public InventoryRef containerInventory;
  public boolean closedAll;
  private MenuSession current;

  @Override
  public MenuSession open(PlayerRef viewer, ChestMenu menu) {
    opened.add(menu);
    current = new MenuSession() {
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
        return true;
      }

      @Override
      public void update(ChestMenu next) {
      }

      @Override
      public void close() {
      }
    };
    return current;
  }

  @Override
  public MenuSession current(PlayerRef viewer) {
    return current;
  }

  @Override
  public void closeAll() {
    closedAll = true;
  }

  @Override
  public StorageView openStorage(PlayerRef viewer, String title, int size, Consumer<StorageView> onClose) {
    storage.add(title);
    storageSizes.add(size);
    storageClose = onClose;
    return storageView;
  }

  @Override
  public StorageView openStorage(PlayerRef viewer, String title, int size, MenuSkin skin, Consumer<StorageView> onClose) {
    platformSkins.add(skin);
    return openStorage(viewer, title, size, onClose);
  }

  @Override
  public InventoryRef openContainer(PlayerRef viewer, BlockRef block, String title, WindowLook look) {
    platformSkins.add(look);
    containers.add(block);
    titles.add(title);
    return containerInventory;
  }

  @Override
  public boolean openStation(PlayerRef viewer, CraftingStation station, String title, WindowLook look) {
    platformSkins.add(look);
    stations.add(station);
    titles.add(title);
    return true;
  }

  @Override
  public InventoryRef openEnderChest(PlayerRef viewer, String title, WindowLook look) {
    platformSkins.add(look);
    titles.add(title);
    return containerInventory;
  }

  @Override
  public ContainerWindow containerWindow(BlockRef block) {
    return containerWindow;
  }

  @Override
  public StorageView currentStorage(PlayerRef viewer) {
    return null;
  }
}

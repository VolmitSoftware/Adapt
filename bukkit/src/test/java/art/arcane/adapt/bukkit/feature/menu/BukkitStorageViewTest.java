package art.arcane.adapt.bukkit.feature.menu;

import art.arcane.adapt.client.protocol.ServerFrame;
import art.arcane.adapt.client.server.panel.ClientAwareMenuHost;
import art.arcane.adapt.client.server.panel.PanelLink;
import art.arcane.adapt.client.skin.SkinPlan;
import art.arcane.adapt.pack.FakePackWindows;
import art.arcane.adapt.pack.PackSamples;
import art.arcane.adapt.pack.menu.PackMenuHost;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.menu.StorageView;
import io.papermc.paper.registry.RegistryAccess;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.Registry;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MenuType;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.mockito.invocation.InvocationOnMock;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * A storage window has to be found while open and report its close, or its owner thinks it is open forever and what was
 * put in it is never saved. Spigot 26.3 opens a dispenser inventory as a block entity menu: the holder is gone and the
 * open view's top inventory is a new wrapper over the same container. Paper keeps the holder and the wrapper.
 */
class BukkitStorageViewTest {
  private static final MenuSkin BAG = MenuSkin.dispenserStorage("test:bag", "crafting");
  private static final MenuSkin NOTED_BAG = MenuSkin.builder("test:bag", "crafting")
      .panel(0, 0, MenuSkin.DISPENSER_SIDE, MenuSkin.DISPENSER_SIDE, "").note("2/9").build();

  private final List<StorageView> closed = new ArrayList<>();
  private final List<Listener> listeners = new ArrayList<>();
  private PlayerRef viewer;
  private Player player;
  private InventoryView view;
  private BukkitMenuHost host;
  private MockedStatic<Bukkit> bukkit;
  private boolean spigot;
  private Inventory crafting;
  private Inventory shown;

  /** InventoryType's constants read the menu registry, so they are built against a mocked registry access. */
  @BeforeAll
  static void menuTypes() {
    RegistryAccess access = mock(RegistryAccess.class, RETURNS_DEEP_STUBS);
    try (MockedStatic<RegistryAccess> registryAccess = mockStatic(RegistryAccess.class)) {
      registryAccess.when(RegistryAccess::registryAccess).thenReturn(access);
      Registry<MenuType> menus = Registry.MENU;
      doAnswer((InvocationOnMock call) -> mock(MenuType.Typed.class)).when(menus).getOrThrow(any(Key.class));
      InventoryType.values();
    }
  }

  @BeforeEach
  void setUp() {
    UUID id = UUID.randomUUID();
    player = mock(Player.class);
    when(player.getUniqueId()).thenReturn(id);
    crafting = wrapper(new Container(InventoryType.CRAFTING, 5), player);
    shown = crafting;
    view = mock(InventoryView.class);
    when(view.getTopInventory()).thenAnswer((InvocationOnMock call) -> shown);
    when(player.getOpenInventory()).thenReturn(view);
    when(player.openInventory(any(Inventory.class))).thenAnswer((InvocationOnMock call) -> {
      open(call.getArgument(0));
      return view;
    });
    doAnswer((InvocationOnMock call) -> {
      closeShown();
      return null;
    }).when(player).closeInventory();
    viewer = mock(PlayerRef.class);
    when(viewer.unwrap()).thenReturn(player);
    when(viewer.uuid()).thenReturn(id);
    PluginManager plugins = mock(PluginManager.class);
    doAnswer((InvocationOnMock call) -> {
      listeners.add(call.getArgument(0));
      return null;
    }).when(plugins).registerEvents(any(Listener.class), any(Plugin.class));
    Server server = mock(Server.class);
    when(server.getPluginManager()).thenReturn(plugins);
    JavaPlugin plugin = mock(JavaPlugin.class);
    when(plugin.getServer()).thenReturn(server);
    host = new BukkitMenuHost(plugin);
    bukkit = mockStatic(Bukkit.class);
    bukkit.when(() -> Bukkit.createInventory(any(InventoryHolder.class), eq(InventoryType.DISPENSER), anyString()))
        .thenAnswer((InvocationOnMock call) -> wrapper(new Container(InventoryType.DISPENSER, 9),
            spigot ? null : call.<InventoryHolder>getArgument(0)));
    bukkit.when(() -> Bukkit.createInventory(any(InventoryHolder.class), anyInt(), anyString()))
        .thenAnswer((InvocationOnMock call) -> wrapper(new Container(InventoryType.CHEST, call.<Integer>getArgument(1)),
            call.<InventoryHolder>getArgument(0)));
  }

  @AfterEach
  void tearDown() {
    bukkit.close();
  }

  @Test
  void aNineSlotWindowOpensAsTheDispenserItsSkinsAreDrawnForWhereTheServerDropsItsHolder() {
    spigot = true;

    host.openStorage(viewer, "Backpack", 9, null, closed::add);

    assertThat(shown.getType()).isEqualTo(InventoryType.DISPENSER);
    assertThat(shown.getSize()).isEqualTo(9);
    assertThat(SkinPlan.Window.storage(9)).isEqualTo(SkinPlan.Window.DISPENSER);
  }

  @Test
  void depositsSitInTheWindowWhenItsCloseIsReportedWhereTheServerRewrapsTheDispenser() {
    spigot = true;
    StorageView window = host.openStorage(viewer, "Backpack", 9, null, closed::add);
    ItemStack clicked = mock(ItemStack.class);
    ItemStack shifted = mock(ItemStack.class);

    assertThat(shown).isNotSameAs(((BukkitStorageView) window).getInventory());
    assertThat(window.isOpen()).isTrue();
    assertThat(host.currentStorage(viewer)).isSameAs(window);
    shown.setItem(0, clicked);
    assertThat(host.currentStorage(viewer)).isSameAs(window);
    shown.setItem(4, shifted);
    closeShown();

    assertThat(closed).containsExactly(window);
    assertThat(((BukkitStorageView) window).getInventory().getItem(0)).isSameAs(clicked);
    assertThat(((BukkitStorageView) window).getInventory().getItem(4)).isSameAs(shifted);
    assertThat(window.isOpen()).isFalse();
    assertThat(host.currentStorage(viewer)).isNull();
  }

  @Test
  void aWindowClosedByItsOwnerReportsOnceAndTheNextOpenIsFoundWhereTheServerRewrapsTheDispenser() {
    spigot = true;
    StorageView first = host.openStorage(viewer, "Backpack", 9, null, closed::add);

    first.close();
    StorageView second = host.openStorage(viewer, "Backpack", 9, null, closed::add);

    assertThat(closed).containsExactly(first);
    assertThat(host.currentStorage(viewer)).isSameAs(second);
    closeShown();
    assertThat(closed).containsExactly(first, second);
    assertThat(host.currentStorage(viewer)).isNull();
  }

  @Test
  void aWindowOpenedOverAnotherReportsTheFirstCloseAndIsFoundWhereTheServerRewrapsTheDispenser() {
    spigot = true;
    StorageView first = host.openStorage(viewer, "Backpack", 9, null, closed::add);

    StorageView second = host.openStorage(viewer, "Saddlebag", 9, null, closed::add);

    assertThat(closed).containsExactly(first);
    assertThat(host.currentStorage(viewer)).isSameAs(second);
  }

  @Test
  void aNineSlotWindowStaysADispenserAndIsFoundWhereTheServerKeepsItsHolder() {
    StorageView window = host.openStorage(viewer, "Backpack", 9, null, closed::add);

    assertThat(shown.getType()).isEqualTo(InventoryType.DISPENSER);
    assertThat(host.currentStorage(viewer)).isSameAs(window);
    closeShown();
    assertThat(closed).containsExactly(window);
  }

  /**
   * The Adapt client claims an announced skin for the next generic_3x3 screen, which a dispenser window opens as, on
   * Spigot ({@code true}) exactly as on Paper.
   */
  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void theAdaptClientsSkinIsAnnouncedForTheDispenserAndFollowsReskinsOnEitherServer(boolean spigotServer) {
    spigot = spigotServer;
    List<ServerFrame> frames = new ArrayList<>();
    ClientAwareMenuHost client = new ClientAwareMenuHost(host, new SkinLink(frames),
        (PlayerRef owner, Runnable task, Runnable retired) -> task.run());

    StorageView window = client.openStorage(viewer, "Backpack", 9, BAG, closed::add);
    window.reskin(NOTED_BAG);

    assertThat(shown.getType()).isEqualTo(InventoryType.DISPENSER);
    assertThat(((ServerFrame.SkinOpen) frames.get(0)).skin().rows()).isEqualTo(SkinPlan.Window.DISPENSER.rows());
    assertThat(client.currentStorage(viewer)).isSameAs(window);
    assertThat(((ServerFrame.SkinUpdate) frames.get(1)).skin().skin()).isEqualTo(NOTED_BAG);
  }

  /** A pack viewer's page is drawn into the title for the dispenser grid and redrawn when the note changes, on either server. */
  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void thePackPageIsDrawnForTheDispenserAndRedrawnOnReskinsOnEitherServer(boolean spigotServer) {
    spigot = spigotServer;
    FakePackWindows windows = new FakePackWindows();
    PackMenuHost pack = new PackMenuHost(host, windows, (PlayerRef reader) -> true, PackSamples::resources);

    StorageView window = pack.openStorage(viewer, "Backpack", 9, BAG, closed::add);
    window.reskin(NOTED_BAG);

    assertThat(shown.getType()).isEqualTo(InventoryType.DISPENSER);
    assertThat(pack.currentStorage(viewer)).isSameAs(window);
    assertThat(windows.retitled).hasSize(2);
    assertThat(windows.retitledText()).contains("Backpack").contains("2/9");
  }

  /** As the server opens a window: the open one closes first, and Spigot shows a dispenser through a new wrapper. */
  private void open(Inventory inventory) {
    if (shown != crafting) {
      closeShown();
    }
    Container container = ((Wrapper) Proxy.getInvocationHandler(inventory)).container();
    shown = spigot && container.type() == InventoryType.DISPENSER ? wrapper(container, null) : inventory;
  }

  /** The close event fires while the window is still the open one. */
  private void closeShown() {
    InventoryCloseEvent close = mock(InventoryCloseEvent.class);
    when(close.getInventory()).thenReturn(shown);
    when(close.getPlayer()).thenReturn(player);
    when(close.getView()).thenReturn(view);
    fire(close);
    shown = crafting;
  }

  /** Calls every registered handler that takes {@code event}, as the plugin manager does. */
  private void fire(Event event) {
    for (Listener listener : listeners) {
      for (Method method : listener.getClass().getMethods()) {
        if (method.isAnnotationPresent(EventHandler.class) && method.getParameterCount() == 1
            && method.getParameterTypes()[0].isInstance(event)) {
          try {
            method.invoke(listener, event);
          } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
          }
        }
      }
    }
  }

  private static Inventory wrapper(Container container, InventoryHolder holder) {
    return (Inventory) Proxy.newProxyInstance(Inventory.class.getClassLoader(), new Class<?>[]{Inventory.class},
        new Wrapper(container, holder));
  }

  /** The server-side container behind the inventory wrappers plugins see. */
  private record Container(InventoryType type, ItemStack[] items) {
    private Container(InventoryType type, int size) {
      this(type, new ItemStack[size]);
    }
  }

  /** A CraftInventory over {@code container}: equal to every other wrapper over the same container, as on both servers. */
  private record Wrapper(Container container, InventoryHolder holder) implements InvocationHandler {
    @Override
    public Object invoke(Object proxy, Method method, Object[] args) {
      return switch (method.getName()) {
        case "equals" -> args[0] != null && Proxy.isProxyClass(args[0].getClass())
            && Proxy.getInvocationHandler(args[0]) instanceof Wrapper other && other.container == container;
        case "hashCode" -> System.identityHashCode(container);
        case "toString" -> container.type() + " inventory";
        case "getHolder" -> holder;
        case "getType" -> container.type();
        case "getSize" -> container.items().length;
        case "getItem" -> container.items()[(Integer) args[0]];
        case "setItem" -> {
          container.items()[(Integer) args[0]] = (ItemStack) args[1];
          yield null;
        }
        default -> throw new UnsupportedOperationException(method.getName());
      };
    }
  }

  /** A client that negotiated skins, keeping every frame sent to it. */
  private record SkinLink(List<ServerFrame> frames) implements PanelLink {
    @Override
    public boolean capable(UUID viewer) {
      return false;
    }

    @Override
    public boolean skins(UUID viewer) {
      return true;
    }

    @Override
    public boolean send(UUID viewer, ServerFrame frame) {
      frames.add(frame);
      return true;
    }
  }
}

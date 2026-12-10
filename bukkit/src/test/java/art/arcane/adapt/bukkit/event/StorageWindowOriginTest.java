package art.arcane.adapt.bukkit.event;

import art.arcane.adapt.bukkit.feature.menu.BukkitMenuHost;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.event.AdaptEventBus;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.menu.StorageView;
import io.papermc.paper.registry.RegistryAccess;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Registry;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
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
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Spigot builds a 9-slot storage window on a detached dispenser block entity placed at 0,0,0 of the viewer's world, so
 * its holder and location resolve to whatever container stands at the world origin. Paper keeps the window's holder,
 * but the block entity still sits at the origin. A chest placed there must never be reported as the window's block.
 */
class StorageWindowOriginTest {
  private final List<Throwable> failures = new ArrayList<>();
  private final AdaptEventBus bus = new AdaptEventBus((Object owner, AdaptEvent event, Throwable error) -> failures.add(error));
  private MockedStatic<Bukkit> bukkit;
  private boolean spigot;
  private Player player;
  private InventoryView view;
  private Inventory shown;
  private Chest originChest;
  private Location origin;
  private Container originChestContents;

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
    World world = mock(World.class);
    lenient().when(world.getUID()).thenReturn(UUID.randomUUID());
    origin = new Location(world, 0D, 0D, 0D);
    Block originBlock = mock(Block.class);
    lenient().when(originBlock.getWorld()).thenReturn(world);
    lenient().when(originBlock.getLocation()).thenReturn(origin);
    originChest = mock(Chest.class);
    lenient().when(originChest.getBlock()).thenReturn(originBlock);
    lenient().when(originChest.getLocation()).thenReturn(origin);
    originChestContents = new Container(InventoryType.CHEST, 27);
    lenient().when(originChest.getInventory()).thenAnswer((InvocationOnMock call) -> wrapper(originChestContents, originChest));

    player = mock(Player.class);
    lenient().when(player.getUniqueId()).thenReturn(UUID.randomUUID());
    lenient().when(player.getWorld()).thenReturn(world);
    view = mock(InventoryView.class);
    lenient().when(view.getPlayer()).thenReturn(player);
    lenient().when(view.getTopInventory()).thenAnswer((InvocationOnMock call) -> shown);
    lenient().when(player.getOpenInventory()).thenReturn(view);
    lenient().when(player.openInventory(any(Inventory.class))).thenAnswer((InvocationOnMock call) -> {
      Container container = ((Wrapper) Proxy.getInvocationHandler(call.getArgument(0))).container();
      shown = spigot ? wrapper(container, originChest) : call.getArgument(0);
      return view;
    });

    bukkit = mockStatic(Bukkit.class);
    bukkit.when(() -> Bukkit.createInventory(any(InventoryHolder.class), eq(InventoryType.DISPENSER), anyString()))
        .thenAnswer((InvocationOnMock call) -> wrapper(new Container(InventoryType.DISPENSER, 9),
            spigot ? originChest : call.<InventoryHolder>getArgument(0)));
    bukkit.when(() -> Bukkit.createInventory(any(InventoryHolder.class), anyInt(), anyString()))
        .thenAnswer((InvocationOnMock call) -> wrapper(new Container(InventoryType.CHEST, call.<Integer>getArgument(1)),
            call.<InventoryHolder>getArgument(0)));
  }

  @AfterEach
  void tearDown() {
    bukkit.close();
    assertThat(failures).isEmpty();
  }

  @ParameterizedTest(name = "spigot={0}")
  @ValueSource(booleans = {true, false})
  void theBackpackWindowReportsNoBlockWhereAChestStandsAtTheWorldOrigin(boolean spigotServer) {
    spigot = spigotServer;
    PlayerRef viewer = BukkitRefs.player(player);
    StorageView window = openBackpack(viewer);
    List<InventoryOpenEvent> opened = new ArrayList<>();
    bus.register(this, InventoryOpenEvent.class, EventPriority.NORMAL, opened::add);
    org.bukkit.event.inventory.InventoryOpenEvent open = mock(org.bukkit.event.inventory.InventoryOpenEvent.class);
    when(open.getInventory()).thenReturn(shown);
    when(open.getPlayer()).thenReturn(player);
    when(open.getView()).thenReturn(view);

    InventoryGapTranslations.OPEN.bridge(open, (AdaptEvent core) ->
        bus.post(core, EventPriority.NORMAL));

    assertThat(window).isNotNull();
    assertThat(opened).hasSize(1);
    assertThat(opened.get(0).holderBlock()).isNull();
    assertThat(opened.get(0).holderEntity()).isNull();
    assertThat(GapEventMaps.holderBlock(shown)).isNull();
    assertThat(viewer.openContainerBlock()).isEmpty();
    assertThat(viewer.openMenuLocation()).isNull();
  }

  /** The guard reads the window, not the block: a real chest still reports itself, wherever it stands. */
  @Test
  void aRealChestAtTheWorldOriginStillReportsItself() {
    Inventory chest = wrapper(originChestContents, originChest);
    shown = chest;

    assertThat(GapEventMaps.holderBlock(chest)).isNotNull();
    assertThat(BukkitRefs.player(player).openContainerBlock()).isPresent();
    assertThat(BukkitRefs.player(player).openMenuLocation()).isNotNull();
  }

  /**
   * Another plugin's 3 by 3 or hopper menu is built on the same detached block entity, so on Spigot its holder is the
   * chest at the origin too. That chest's own inventory is not the open one, so it is not the menu's block.
   */
  @ParameterizedTest(name = "{0}")
  @ValueSource(strings = {"DISPENSER", "HOPPER"})
  void anotherPluginsDetachedMenuReportsNoBlockWhereAChestStandsAtTheWorldOrigin(String type) {
    shown = wrapper(new Container(InventoryType.valueOf(type), type.equals("HOPPER") ? 5 : 9), originChest);
    PlayerRef viewer = BukkitRefs.player(player);

    assertThat(GapEventMaps.holderBlock(shown)).isNull();
    assertThat(viewer.openContainerBlock()).isEmpty();
    assertThat(viewer.openMenuLocation()).isNull();
  }

  private StorageView openBackpack(PlayerRef viewer) {
    PluginManager plugins = mock(PluginManager.class);
    doAnswer((InvocationOnMock call) -> null).when(plugins).registerEvents(any(Listener.class), any(Plugin.class));
    Server server = mock(Server.class);
    when(server.getPluginManager()).thenReturn(plugins);
    JavaPlugin plugin = mock(JavaPlugin.class);
    when(plugin.getServer()).thenReturn(server);
    return new BukkitMenuHost(plugin).openStorage(viewer, "Backpack", 9, null, (StorageView closed) -> { });
  }

  private Inventory wrapper(Container container, InventoryHolder holder) {
    return (Inventory) Proxy.newProxyInstance(Inventory.class.getClassLoader(), new Class<?>[]{Inventory.class},
        new Wrapper(container, holder, origin));
  }

  /** The server-side container behind the inventory wrappers plugins see. */
  private record Container(InventoryType type, int size) {
  }

  /**
   * A CraftInventory over {@code container}, equal to every other wrapper over the same container. Its location is the
   * block entity's position, the world origin for both a detached dispenser and the chest placed there.
   */
  private record Wrapper(Container container, InventoryHolder holder, Location location) implements InvocationHandler {
    @Override
    public Object invoke(Object proxy, Method method, Object[] args) {
      return switch (method.getName()) {
        case "equals" -> args[0] != null && Proxy.isProxyClass(args[0].getClass())
            && Proxy.getInvocationHandler(args[0]) instanceof Wrapper other && other.container == container;
        case "hashCode" -> System.identityHashCode(container);
        case "toString" -> container.type() + " inventory";
        case "getHolder" -> holder;
        case "getLocation" -> location;
        case "getType" -> container.type();
        case "getSize" -> container.size();
        default -> throw new UnsupportedOperationException(method.getName());
      };
    }
  }
}

package art.arcane.adapt.pack.menu;

import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.pack.FakeMenuHost;
import art.arcane.adapt.pack.FakePackWindows;
import art.arcane.adapt.pack.Goldens;
import art.arcane.adapt.pack.PackResources;
import art.arcane.adapt.pack.PackSamples;
import art.arcane.adapt.pack.surface.PackSlot;
import art.arcane.adapt.pack.surface.PackSupport;
import art.arcane.adapt.pack.surface.SlotLook;
import art.arcane.adapt.pack.surface.TitleRun;
import art.arcane.adapt.client.skin.SkinPlan;
import art.arcane.adapt.platform.entity.CraftingStation;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuIcon;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuMeta;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.menu.StorageView;
import art.arcane.adapt.platform.menu.WindowLook;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PackMenuHostTest {
  private static final MenuIcon STONE = MenuIcon.of(Id.minecraft("stone"), "Stone", List.of("first", "second"));
  private static final MenuIcon PANE = MenuIcon.of(Id.minecraft("black_stained_glass_pane"), " ", List.of());
  private static final MenuIcon ARROW = MenuIcon.of(Id.minecraft("arrow"), "Back", List.of("to the list"));

  private final FakePlayer player = new FakePlayer("Viewer", new Loc(new FakeWorld("world"), 0, 64, 0));
  private final FakeMenuHost delegate = new FakeMenuHost();
  private final FakePackWindows windows = new FakePackWindows();
  private final Set<PlayerRef> book = new HashSet<>();
  private PackResources resources = PackSamples.resources();
  private final PackMenuHost host = new PackMenuHost(delegate, windows, book::contains, () -> resources);
  private final List<MenuClick> clicks = new ArrayList<>();

  private ChestMenu menu(int rows) {
    return ChestMenu.builder("§6Settings", rows)
        .breadcrumb(List.of("Adapt"))
        .set(0, new MenuButton(STONE, clicks::add))
        .set(1, MenuButton.display(PANE))
        .set(2, MenuButton.display(STONE).withMeta(MenuMeta.role(MenuRole.DECORATION)))
        .set(rows * 9 - 9, new MenuButton(ARROW, clicks::add).withHint(MenuHint.navigation("back")))
        .build();
  }

  @Test
  void viewersWithoutThePackGetTheDelegateUntouched() {
    ChestMenu menu = menu(3);

    MenuSession session = host.open(player, menu);

    assertThat(delegate.opened).containsExactly(menu);
    assertThat(delegate.opened.get(0)).isSameAs(menu);
    assertThat(windows.opened).isEmpty();
    assertThat(host.current(player)).isSameAs(session);
  }

  @Test
  void viewersGetTheDelegateWhileThePackIsNotReady() {
    book.add(player);
    resources = null;
    ChestMenu menu = menu(3);

    host.open(player, menu);

    assertThat(delegate.opened).containsExactly(menu);
    assertThat(windows.opened).isEmpty();
  }

  @Test
  void bookViewersGetTheLedgerSkin() {
    book.add(player);

    MenuSession session = host.open(player, menu(3));

    assertThat(delegate.opened).isEmpty();
    FakePackWindows.Window window = windows.window(player);
    assertThat(window.menu.size()).isEqualTo(27);
    assertThat(window.menu.title()).isEqualTo("§6Settings");
    assertThat(window.surface.titleText()).contains("Adapt / Settings");
    assertThat(window.surface.title()).anySatisfy((TitleRun run) -> assertThat(run.colour()).isEqualTo(0xFFAA00));
    assertThat(window.surface.look(PackSlot.top(1)).hideTooltip()).isTrue();
    assertThat(window.surface.look(PackSlot.top(2)).hideTooltip()).isTrue();
    SlotLook back = window.surface.look(PackSlot.top(18));
    assertThat(back.itemModel()).isEqualTo(Id.adapt("adapt_ui/art/ctl/back"));
    assertThat(window.menu.button(18).icon().lore()).containsExactly("to the list");
    assertThat(window.menu.button(18).icon().type()).isEqualTo(Id.minecraft("book"));
    assertThat(window.menu.button(0).icon()).isSameAs(STONE);
    assertThat(window.surface.look(PackSlot.top(0)).tooltipStyle()).isEqualTo("adapt:tome");
    assertThat(window.surface.lower()).isEmpty();
    assertThat(window.surface.topRowsOnly()).isTrue();
    assertThat(host.current(player)).isSameAs(session);
    Goldens.check("ledger-3", PackSamples.dump(window.menu, window.surface));
  }

  @Test
  void clicksReachTheOriginalHandlerWithTheCallersSession() {
    book.add(player);
    MenuSession session = host.open(player, menu(3));

    windows.window(player).click(0, ClickKind.SHIFT_RIGHT);
    windows.window(player).click(1, ClickKind.LEFT);
    windows.window(player).click(30, ClickKind.LEFT);

    assertThat(clicks).containsExactly(new MenuClick(player, session, 0, ClickKind.SHIFT_RIGHT));
  }

  @Test
  void updatesThroughTheCallersSessionAreSkinnedAgain() {
    book.add(player);
    MenuSession session = host.open(player, menu(3));

    session.update(ChestMenu.builder("Renamed", 3).set(4, MenuButton.display(PANE)).build());

    FakePackWindows.Window window = windows.window(player);
    assertThat(window.updates).isEqualTo(1);
    assertThat(window.surface.titleText()).contains("Renamed");
    assertThat(window.surface.look(PackSlot.top(4)).hideTooltip()).isTrue();
    assertThat(session.menu().title()).isEqualTo("Renamed");
  }

  @Test
  void declaredListsGetTheirKitsPanelPageAndClickThroughWithTheirOwnSlot() {
    book.add(player);
    ChestMenu list = ChestMenu.builder("Anchors", 1).layout(MenuLayout.LIST).theme(Id.adapt("rift"))
        .set(6, new MenuButton(STONE, clicks::add).withMeta(MenuMeta.role(MenuRole.ENTRY).withValue("world 1, 2, 3"))).build();

    MenuSession session = host.open(player, list);

    FakePackWindows.Window window = windows.window(player);
    assertThat(window.menu.size()).isEqualTo(54);
    assertThat(window.surface.titleText()).contains("Anchors").contains("world 1, 2, 3");
    int shown = window.menu.buttons().entrySet().stream().filter((Map.Entry<Integer, MenuButton> entry) ->
        entry.getValue().clickable()).mapToInt(Map.Entry::getKey).findFirst().orElseThrow();
    window.click(shown, ClickKind.RIGHT);
    assertThat(clicks).containsExactly(new MenuClick(player, session, 6, ClickKind.RIGHT));
  }

  @Test
  void skinnedMenusOpenAndUpdateAsTheirSkinPage() {
    book.add(player);
    ChestMenu skinned = menu(3).toBuilder().skin(MenuSkin.builder("test:golem", "golemancy").build()).build();

    MenuSession session = host.open(player, skinned);

    FakePackWindows.Window window = windows.window(player);
    assertThat(window.surface.titleText()).contains("Settings").doesNotContain("Adapt / ");
    windows.window(player).click(0, ClickKind.LEFT);
    assertThat(clicks).containsExactly(new MenuClick(player, session, 0, ClickKind.LEFT));

    session.update(menu(3));
    assertThat(window.surface.titleText()).contains("Adapt / Settings");
    session.update(skinned);
    assertThat(window.surface.titleText()).doesNotContain("Adapt / ");
  }

  @Test
  void freeInventoryMenusKeepThePlayerInventory() {
    book.add(player);

    host.open(player, menu(2).toBuilder().freePlayerInventory(true).build());

    FakePackWindows.Window window = windows.window(player);
    assertThat(window.surface.lower()).isEmpty();
    assertThat(window.surface.topRowsOnly()).isTrue();
    assertThat(window.menu.freePlayerInventory()).isTrue();
  }

  @Test
  void topRowsOnlyViewersGetNoLowerButtons() {
    book.add(player);
    windows.support = PackSupport.NONE;

    host.open(player, menu(6));

    assertThat(windows.window(player).surface.lower()).isEmpty();
    assertThat(windows.window(player).surface.topRowsOnly()).isTrue();
  }

  @Test
  void closingRunsTheMenusCallbackOnceWithTheCallersSession() {
    book.add(player);
    List<MenuSession> closed = new ArrayList<>();
    MenuSession session = host.open(player, menu(1).toBuilder().onClose(closed::add).build());

    windows.window(player).close();

    assertThat(closed).containsExactly(session);
    assertThat(host.current(player)).isSameAs(delegate.current(player));
    assertThat(host.window(player)).isNull();
  }

  @Test
  void storageWindowsAlwaysGoToTheDelegate() {
    book.add(player);

    host.openStorage(player, "Chest", 27, (art.arcane.adapt.platform.menu.StorageView view) -> { });

    assertThat(delegate.storage).containsExactly("Chest");
    assertThat(windows.opened).isEmpty();
  }

  @Test
  void bookViewersSeeASkinnedStorageWindowRetitledWithItsPage() {
    book.add(player);
    delegate.storageView = mock(StorageView.class);

    StorageView view = host.openStorage(player, "Backpack", 27, MenuSkin.storage("test:bag", "crafting", 3), (StorageView closed) -> { });

    assertThat(view).isNotNull();
    assertThat(delegate.storage).containsExactly("Backpack");
    assertThat(delegate.platformSkins).containsExactly((Object) null);
    assertThat(windows.opened).isEmpty();
    assertThat(windows.retitled).hasSize(1);
    assertThat(windows.retitledText()).contains("Backpack");
  }

  @Test
  void bookViewersSeeANineSlotStorageRetitledInPlaceAsItsDispenserWindowStays() {
    book.add(player);
    delegate.storageView = mock(StorageView.class);

    StorageView view = host.openStorage(player, "Backpack", 9, MenuSkin.dispenserStorage("test:bag", "crafting"),
        (StorageView closed) -> { });

    assertThat(view).isNotNull();
    assertThat(delegate.storageSizes).containsExactly(9);
    assertThat(delegate.platformSkins).containsExactly((Object) null);
    assertThat(windows.opened).isEmpty();
    assertThat(windows.retitled).hasSize(1);
    assertThat(windows.retitledText()).contains("Backpack");
  }

  @Test
  void aLaterSkinRedrawsABookViewersStoragePageWithItsNoteOnlyWhenItChanged() {
    book.add(player);
    StorageView opened = mock(StorageView.class);
    when(opened.isOpen()).thenReturn(true);
    delegate.storageView = opened;
    MenuSkin bag = MenuSkin.storage("test:bag", "crafting", 3);
    StorageView view = host.openStorage(player, "Backpack", 27, bag, (StorageView closed) -> { });

    view.reskin(MenuSkin.builder("test:bag", "crafting").panel(0, 0, 9, 3, "").note("5/27").build());
    view.reskin(MenuSkin.builder("test:bag", "crafting").panel(0, 0, 9, 3, "").note("5/27").build());

    assertThat(windows.retitled).hasSize(2);
    assertThat(windows.retitledText()).contains("Backpack").contains("5/27");
    verify(opened, never()).reskin(any(MenuSkin.class));
  }

  @Test
  void viewersWithoutTheBookGetTheSkinAndItsLaterNotesOnThePlatformWindow() {
    StorageView opened = mock(StorageView.class);
    when(opened.isOpen()).thenReturn(true);
    delegate.storageView = opened;
    MenuSkin bag = MenuSkin.storage("test:bag", "crafting", 3);
    MenuSkin noted = MenuSkin.builder("test:bag", "crafting").note("5/27").build();
    StorageView view = host.openStorage(player, "Backpack", 27, bag, (StorageView closed) -> { });

    view.reskin(noted);

    assertThat(delegate.platformSkins).containsExactly(bag);
    assertThat(windows.retitled).isEmpty();
    verify(opened).reskin(noted);
  }

  @Test
  void aSkinnedStorageWindowClosesAsTheWindowItsOpenerHolds() {
    delegate.storageView = mock(StorageView.class);
    List<StorageView> closes = new ArrayList<>();
    StorageView view = host.openStorage(player, "Backpack", 27, MenuSkin.storage("test:bag", "crafting", 3), closes::add);

    delegate.storageClose.accept(delegate.storageView);

    assertThat(closes).containsExactly(view);
  }

  @Test
  void storageStaysPlainForViewersWithoutTheBookSkinsOffTheirWindowsGridAndRefusedWindows() {
    delegate.storageView = mock(StorageView.class);
    host.openStorage(player, "Backpack", 27, MenuSkin.storage("test:bag", "crafting", 3), (StorageView closed) -> { });
    host.openStorage(player, "Backpack", 9, MenuSkin.dispenserStorage("test:bag", "crafting"), (StorageView closed) -> { });

    book.add(player);
    host.openStorage(player, "Backpack", 9, MenuSkin.storage("test:bag", "crafting", 1), (StorageView closed) -> { });
    host.openStorage(player, "Backpack", 27, null, (StorageView closed) -> { });
    host.openStorage(player, "Backpack", 20, MenuSkin.storage("test:bag", "crafting", 3), (StorageView closed) -> { });
    delegate.storageView = null;
    host.openStorage(player, "Backpack", 27, MenuSkin.storage("test:bag", "crafting", 3), (StorageView closed) -> { });
    host.openStorage(player, "Backpack", 9, MenuSkin.dispenserStorage("test:bag", "crafting"), (StorageView closed) -> { });

    assertThat(delegate.storageSizes).containsExactly(27, 9, 9, 27, 20, 27, 9);
    assertThat(windows.retitled).isEmpty();
  }

  private static final WindowLook LOOK = new WindowLook("test:remote", "rift", Id.minecraft("chest"));

  @Test
  void bookViewersSeeARemoteChestRetitledWithItsKitPageUnderItsAdaptTitle() {
    book.add(player);
    delegate.containerWindow = HostMenus.ContainerWindow.chest(6);
    delegate.containerInventory = mock(InventoryRef.class);
    BlockRef block = mock(BlockRef.class);

    InventoryRef opened = host.openContainer(player, block, "Rift Access", LOOK);

    assertThat(opened).isSameAs(delegate.containerInventory);
    assertThat(delegate.containers).containsExactly(block);
    assertThat(delegate.platformSkins).containsExactly((Object) null);
    assertThat(delegate.titles).containsExactly("Rift Access");
    assertThat(windows.retitled).containsExactly(SkinPage.title(resources, MenuSkin.storage("test:remote", "rift", 6),
        SkinPlan.Window.chest(6), "Rift Access"));
  }

  @Test
  void bookViewersSeeHopperAndDispenserContainersOnTheirOwnGrid() {
    book.add(player);
    delegate.containerInventory = mock(InventoryRef.class);
    BlockRef block = mock(BlockRef.class);

    delegate.containerWindow = HostMenus.ContainerWindow.HOPPER;
    host.openContainer(player, block, "Rift Access", LOOK);
    delegate.containerWindow = HostMenus.ContainerWindow.DISPENSER;
    host.openContainer(player, block, "Rift Access", LOOK);

    assertThat(windows.retitled).containsExactly(
        SkinPage.title(resources, SkinPlan.Window.HOPPER.skin("test:remote", "rift"), SkinPlan.Window.HOPPER, "Rift Access"),
        SkinPage.title(resources, MenuSkin.dispenserStorage("test:remote", "rift"), SkinPlan.Window.DISPENSER, "Rift Access"));
  }

  @Test
  void bookViewersSeeStationWindowsUnderTheKitHeaderAndTheirTitle() {
    book.add(player);
    delegate.containerInventory = mock(InventoryRef.class);
    delegate.containerWindow = HostMenus.ContainerWindow.STATION;
    WindowLook brewing = new WindowLook("brewing:pocket_stand", "brewing", Id.minecraft("brewing_stand"));

    host.openContainer(player, mock(BlockRef.class), "Pocket Stand", brewing);
    assertThat(host.openStation(player, CraftingStation.ANVIL, "Portable Anvil", LOOK)).isTrue();

    assertThat(delegate.stations).containsExactly(CraftingStation.ANVIL);
    assertThat(delegate.titles).containsExactly("Pocket Stand", "Portable Anvil");
    assertThat(delegate.platformSkins).containsExactly(null, null);
    assertThat(windows.retitled).containsExactly(
        SkinPage.title(resources, MenuSkin.builder("brewing:pocket_stand", "brewing").build(), SkinPlan.Window.STATION, "Pocket Stand"),
        SkinPage.title(resources, MenuSkin.builder("test:remote", "rift").build(), SkinPlan.Window.STATION, "Portable Anvil"));
    assertThat(windows.retitledText()).contains("Portable Anvil");
  }

  @Test
  void bookViewersSeeTheEnderChestAsAThreeRowChestPage() {
    book.add(player);
    delegate.containerInventory = mock(InventoryRef.class);

    assertThat(host.openEnderChest(player, "Rift Ender Chest", LOOK)).isSameAs(delegate.containerInventory);

    assertThat(delegate.titles).containsExactly("Rift Ender Chest");
    assertThat(windows.retitled).containsExactly(SkinPage.title(resources, MenuSkin.storage("test:remote", "rift", 3),
        SkinPlan.Window.chest(3), "Rift Ender Chest"));
  }

  @Test
  void plainLooksRefusedOpensAndViewersWithoutTheBookKeepTheTitleOnly() {
    book.add(player);
    BlockRef block = mock(BlockRef.class);
    delegate.containerInventory = mock(InventoryRef.class);
    host.openContainer(player, block, "Chest", null);

    delegate.containerWindow = HostMenus.ContainerWindow.chest(3);
    delegate.containerInventory = null;
    host.openContainer(player, block, "Rift Access", LOOK);
    host.openEnderChest(player, "Rift Ender Chest", LOOK);

    book.clear();
    delegate.containerInventory = mock(InventoryRef.class);
    host.openContainer(player, block, "Rift Access", LOOK);
    host.openStation(player, CraftingStation.LOOM, "Portable Loom", LOOK);

    assertThat(delegate.containers).hasSize(3);
    assertThat(delegate.titles).containsExactly("Chest", "Rift Access", "Rift Ender Chest", "Rift Access", "Portable Loom");
    assertThat(windows.retitled).isEmpty();
  }

  @Test
  void closeAllClosesPackWindowsAndTheDelegate() {
    book.add(player);
    host.open(player, menu(3));

    host.closeAll();

    assertThat(windows.window(player)).isNull();
    assertThat(delegate.closedAll).isTrue();
  }
}

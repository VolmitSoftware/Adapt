package art.arcane.adapt.client.server.panel;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.client.protocol.ClientFrame;
import art.arcane.adapt.client.protocol.FrameCodec;
import art.arcane.adapt.client.protocol.FrameLimits;
import art.arcane.adapt.client.protocol.HintKind;
import art.arcane.adapt.client.protocol.PanelDress;
import art.arcane.adapt.client.protocol.PanelLayout;
import art.arcane.adapt.client.protocol.PanelTile;
import art.arcane.adapt.client.protocol.PanelView;
import art.arcane.adapt.client.protocol.ServerFrame;
import art.arcane.adapt.client.protocol.SkinView;
import art.arcane.adapt.client.protocol.TileHint;
import art.arcane.adapt.client.protocol.TileRole;
import art.arcane.adapt.client.view.IconRef;
import art.arcane.adapt.client.skin.SkinPlan;
import art.arcane.adapt.platform.entity.CraftingStation;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuAction;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuIcon;
import art.arcane.adapt.platform.menu.MenuMeta;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.menu.StorageView;
import art.arcane.adapt.platform.menu.WindowLook;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.MockedEngine;
import art.arcane.adapt.testkit.ThrowingPresentation;
import art.arcane.adapt.util.common.inventorygui.GuiElement;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class ClientAwareMenuHostTest {
  private static final MenuIcon STONE = MenuIcon.of(Id.minecraft("stone"), "Stone", List.of("a", "b"));

  private final FakePlayer player = new FakePlayer("Viewer", new Loc(new FakeWorld("world"), 0, 64, 0));
  private final RecordingLink link = new RecordingLink();
  private final FakeHost delegate = new FakeHost();
  private final List<Runnable> queued = new ArrayList<>();
  private boolean queue;
  private final ClientAwareMenuHost host = new ClientAwareMenuHost(delegate, link,
      (PlayerRef viewer, Runnable task, Runnable retired) -> {
        if (queue) {
          queued.add(task);
        } else {
          task.run();
        }
      });

  @Test
  void viewersWithoutThePanelCapabilityGetTheDelegateChest() {
    ChestMenu menu = menu("Menu", (MenuClick click) -> { });

    MenuSession session = host.open(player, menu);

    assertThat(delegate.opened).containsExactly(menu);
    assertThat(link.frames).isEmpty();
    assertThat(host.current(player)).isSameAs(session).isSameAs(delegate.current(player));
  }

  @Test
  void capableViewersGetANativePanel() {
    link.capable.add(player.uuid());
    ChestMenu menu = menu("Menu", (MenuClick click) -> { });

    MenuSession session = host.open(player, menu);

    assertThat(delegate.opened).isEmpty();
    PanelView view = ((ServerFrame.PanelOpen) link.frames.get(0)).panel();
    assertThat(view.revision()).isZero();
    assertThat(view.title()).isEqualTo("Menu");
    assertThat(view.rows()).isEqualTo(1);
    assertThat(view.tiles()).containsExactly(new PanelTile(4, IconRef.item("minecraft:stone"), 1, "Stone",
        List.of("a", "b"), false, null, TileRole.ENTRY, "", "", null, List.of()));
    assertThat(view.layout()).isEqualTo(PanelLayout.LIST);
    assertThat(host.current(player)).isSameAs(session);
    assertThat(session.isOpen()).isTrue();
    assertThat(session.menu()).isSameAs(menu);
  }

  @Test
  void themedClientsGetTheMenusThemeAndBarsAndOthersGetNoDress() {
    link.capable.add(player.uuid());
    ChestMenu menu = ChestMenu.builder("Pets", 1).theme(Id.adapt("taming"))
        .set(2, new MenuButton(STONE, (MenuClick click) -> { }).withMeta(MenuMeta.role(MenuRole.ENTRY).withProgress(0.25))).build();

    host.open(player, menu);
    assertThat(((ServerFrame.PanelOpen) link.frames.get(0)).panel().dress()).isNull();

    link.themed.add(player.uuid());
    host.open(player, menu.toBuilder().build());
    PanelDress dress = ((ServerFrame.PanelUpdate) link.frames.get(link.frames.size() - 1)).panel().dress();
    assertThat(dress.theme()).isEqualTo("adapt:taming");
    assertThat(dress.progress(2)).isEqualTo(0.25);
    assertThat(dress.progress(3)).isNull();
  }

  @Test
  void updatesBumpTheRevisionAndSkipIdenticalContent() {
    link.capable.add(player.uuid());
    MenuSession session = host.open(player, menu("Menu", (MenuClick click) -> { }));

    session.update(menu("Menu", (MenuClick click) -> { }));
    assertThat(link.frames).hasSize(1);

    session.update(ChestMenu.builder("Menu", 2).set(4, MenuButton.display(STONE.withAmount(3))).build());
    session.update(ChestMenu.builder("Renamed", 2).set(4, MenuButton.display(STONE.withAmount(3))).build());

    assertThat(link.frames).hasSize(3);
    PanelView second = ((ServerFrame.PanelUpdate) link.frames.get(1)).panel();
    PanelView third = ((ServerFrame.PanelUpdate) link.frames.get(2)).panel();
    assertThat(second.revision()).isEqualTo(1);
    assertThat(second.rows()).isEqualTo(2);
    assertThat(second.tiles().get(0).amount()).isEqualTo(3);
    assertThat(third.revision()).isEqualTo(2);
    assertThat(third.title()).isEqualTo("Renamed");
    assertThat(third.sessionId()).isEqualTo(second.sessionId());
  }

  @Test
  void reopeningTheSameTitleUpdatesInPlace() {
    link.capable.add(player.uuid());
    MenuSession first = host.open(player, menu("Menu", (MenuClick click) -> { }));

    MenuSession second = host.open(player, ChestMenu.builder("Menu", 1).set(0, MenuButton.display(STONE)).build());

    assertThat(second).isSameAs(first);
    assertThat(link.frames.get(1)).isInstanceOf(ServerFrame.PanelUpdate.class);
  }

  @Test
  void clicksRunTheButtonWithTheClickKind() {
    link.capable.add(player.uuid());
    List<MenuClick> clicks = new ArrayList<>();
    MenuSession session = host.open(player, menu("Menu", clicks::add));
    int id = openedId();

    host.panels().click(player.uuid(), new ClientFrame.PanelClick(id, 0, 4, ClickKind.SHIFT_RIGHT));
    host.panels().click(player.uuid(), new ClientFrame.PanelClick(id, 0, 5, ClickKind.LEFT));
    host.panels().click(player.uuid(), new ClientFrame.PanelClick(id + 1, 0, 4, ClickKind.LEFT));
    host.panels().click(UUID.randomUUID(), new ClientFrame.PanelClick(id, 0, 4, ClickKind.LEFT));

    assertThat(clicks).containsExactly(new MenuClick(player, session, 4, ClickKind.SHIFT_RIGHT));
  }

  @Test
  void displayOnlyTilesIgnoreClicks() {
    link.capable.add(player.uuid());
    host.open(player, ChestMenu.builder("Menu", 1).set(4, MenuButton.display(STONE)).build());

    host.panels().click(player.uuid(), new ClientFrame.PanelClick(openedId(), 0, 4, ClickKind.LEFT));

    assertThat(link.frames).hasSize(1);
  }

  @Test
  void staleRevisionsAreIgnoredAndAnsweredWithTheCurrentLayout() {
    link.capable.add(player.uuid());
    List<MenuClick> clicks = new ArrayList<>();
    MenuSession session = host.open(player, menu("Menu", clicks::add));
    session.update(ChestMenu.builder("Menu", 1).set(4, new MenuButton(STONE.withAmount(2), clicks::add)).build());

    host.panels().click(player.uuid(), new ClientFrame.PanelClick(openedId(), 0, 4, ClickKind.LEFT));

    assertThat(clicks).isEmpty();
    ServerFrame.PanelUpdate answer = (ServerFrame.PanelUpdate) link.frames.get(link.frames.size() - 1);
    assertThat(answer.panel().revision()).isEqualTo(1);

    host.panels().click(player.uuid(), new ClientFrame.PanelClick(openedId(), 1, 4, ClickKind.LEFT));
    assertThat(clicks).hasSize(1);
  }

  @Test
  void clicksRunOnTheViewersThread() {
    link.capable.add(player.uuid());
    List<MenuClick> clicks = new ArrayList<>();
    host.open(player, menu("Menu", clicks::add));
    queue = true;

    host.panels().click(player.uuid(), new ClientFrame.PanelClick(openedId(), 0, 4, ClickKind.LEFT));

    assertThat(clicks).isEmpty();
    queued.forEach(Runnable::run);
    assertThat(clicks).hasSize(1);
  }

  @Test
  void clicksQueuedBeforeACloseAreDropped() {
    link.capable.add(player.uuid());
    List<MenuClick> clicks = new ArrayList<>();
    MenuSession session = host.open(player, menu("Menu", clicks::add));
    queue = true;
    host.panels().click(player.uuid(), new ClientFrame.PanelClick(openedId(), 0, 4, ClickKind.LEFT));

    session.close();
    queued.forEach(Runnable::run);

    assertThat(clicks).isEmpty();
  }

  @Test
  void typedTextReachesTheHintInput() {
    link.capable.add(player.uuid());
    List<String> typed = new ArrayList<>();
    MenuHint field = MenuHint.text("old", (MenuClick context, String text) -> typed.add(context.slot() + ":" + text));
    host.open(player, ChestMenu.builder("Menu", 1).set(2, MenuButton.display(STONE).withHint(field))
        .set(3, MenuButton.display(STONE)).build());

    host.panels().input(player.uuid(), new ClientFrame.PanelInput(openedId(), 0, 2, "new"));
    host.panels().input(player.uuid(), new ClientFrame.PanelInput(openedId(), 0, 3, "ignored"));
    host.panels().input(player.uuid(), new ClientFrame.PanelInput(openedId(), 4, 2, "stale"));

    assertThat(typed).containsExactly("2:new");
  }

  @Test
  void closingInCodeSendsCloseAndRunsOnCloseOnce() {
    link.capable.add(player.uuid());
    List<MenuSession> closed = new ArrayList<>();
    MenuSession session = host.open(player, closing("Menu", closed::add));

    session.close();
    session.close();
    host.panels().closed(player.uuid(), new ClientFrame.PanelClosed(openedId()));

    assertThat(closed).containsExactly(session);
    assertThat(link.frames).contains(new ServerFrame.PanelClose(openedId()));
    assertThat(session.isOpen()).isFalse();
    assertThat(host.current(player)).isNull();
  }

  @Test
  void theClientClosingRunsOnCloseWithoutEchoingAClose() {
    link.capable.add(player.uuid());
    List<MenuSession> closed = new ArrayList<>();
    MenuSession session = host.open(player, closing("Menu", closed::add));

    host.panels().closed(player.uuid(), new ClientFrame.PanelClosed(openedId()));
    host.panels().closed(player.uuid(), new ClientFrame.PanelClosed(openedId()));
    session.close();

    assertThat(closed).containsExactly(session);
    assertThat(link.frames).hasSize(1);
    assertThat(host.current(player)).isNull();
  }

  @Test
  void onCloseSeesTheReplacementAsCurrent() {
    link.capable.add(player.uuid());
    List<MenuSession> seen = new ArrayList<>();
    MenuSession first = host.open(player, closing("First", (MenuSession closed) -> seen.add(host.current(player))));

    MenuSession second = host.open(player, menu("Second", (MenuClick click) -> { }));

    assertThat(second).isNotSameAs(first);
    assertThat(seen).containsExactly(second);
    assertThat(first.isOpen()).isFalse();
    assertThat(link.frames.get(1)).isInstanceOf(ServerFrame.PanelOpen.class);
    assertThat(((ServerFrame.PanelOpen) link.frames.get(1)).panel().sessionId()).isNotEqualTo(openedId());
  }

  @Test
  void quitRunsOnCloseOnce() {
    link.capable.add(player.uuid());
    List<MenuSession> closed = new ArrayList<>();
    host.open(player, closing("Menu", closed::add));

    host.panels().quit(player.uuid());
    host.panels().quit(player.uuid());

    assertThat(closed).hasSize(1);
    assertThat(host.current(player)).isNull();
  }

  @Test
  void aNativeOpenClosesAChestOpenedBeforeNegotiation() {
    List<MenuSession> closed = new ArrayList<>();
    MenuSession chest = host.open(player, closing("Chest", closed::add));
    link.capable.add(player.uuid());

    host.open(player, menu("Panel", (MenuClick click) -> { }));

    assertThat(closed).containsExactly(chest);
    assertThat(delegate.current(player)).isNull();
  }

  @Test
  void storageAlwaysUsesTheDelegateAndClosesAnOpenPanel() {
    link.capable.add(player.uuid());
    List<MenuSession> closed = new ArrayList<>();
    MenuSession panel = host.open(player, closing("Menu", closed::add));

    StorageView storage = host.openStorage(player, "Bag", 27, null);

    assertThat(storage).isSameAs(delegate.storage);
    assertThat(host.currentStorage(player)).isSameAs(delegate.storage);
    assertThat(closed).containsExactly(panel);
    assertThat(link.frames).contains(new ServerFrame.PanelClose(openedId()));
  }

  @Test
  void aPanelOpenedOverAStorageWindowClosesTheWindowFirst() {
    link.capable.add(player.uuid());
    List<StorageView> closed = new ArrayList<>();
    StorageView storage = host.openStorage(player, "Bag", 27, closed::add);

    host.open(player, menu("Menu", (MenuClick click) -> { }));

    assertThat(closed).containsExactly(storage);
    assertThat(host.currentStorage(player)).isNull();
  }

  @Test
  void menusThatTakeItemsFromTheCursorOpenAsAChestAndCloseAnOpenPanel() {
    link.capable.add(player.uuid());
    List<MenuSession> closed = new ArrayList<>();
    MenuSession panel = host.open(player, closing("Roster", closed::add));
    ChestMenu golem = ChestMenu.builder("Golem", 1).set(4, new MenuButton(STONE, (MenuClick click) -> { }))
        .freePlayerInventory(true).build();

    MenuSession chest = host.open(player, golem);

    assertThat(delegate.opened).containsExactly(golem);
    assertThat(closed).containsExactly(panel);
    assertThat(link.frames).contains(new ServerFrame.PanelClose(openedId()));
    assertThat(host.current(player)).isSameAs(chest).isSameAs(delegate.current(player));
  }

  @Test
  void withdrawingContinuesTheSameSessionAsAChest() {
    link.capable.add(player.uuid());
    List<MenuSession> closed = new ArrayList<>();
    List<MenuClick> clicks = new ArrayList<>();
    ChestMenu menu = ChestMenu.builder("Menu", 1).set(4, new MenuButton(STONE, clicks::add))
        .onClose(closed::add).build();
    MenuSession session = host.open(player, menu);
    link.capable.remove(player.uuid());

    host.panels().withdrawn(player.uuid());

    assertThat(delegate.opened).hasSize(1);
    assertThat(delegate.opened.get(0).buttons()).isEqualTo(menu.buttons());
    assertThat(host.current(player)).isSameAs(session);
    assertThat(session.isOpen()).isTrue();
    assertThat(session.menu()).isSameAs(menu);

    ChestMenu next = ChestMenu.builder("Menu", 1).set(4, new MenuButton(STONE.withAmount(5), clicks::add))
        .onClose(closed::add).build();
    session.update(next);
    assertThat(delegate.session.menu().button(4).icon().amount()).isEqualTo(5);
    assertThat(session.menu()).isSameAs(next);

    delegate.session.close();
    assertThat(closed).containsExactly(session);
    assertThat(session.isOpen()).isFalse();
    assertThat(host.current(player)).isNull();
  }

  @Test
  void withdrawingWhileOfflineClosesInstead() {
    link.capable.add(player.uuid());
    List<MenuSession> closed = new ArrayList<>();
    host.open(player, closing("Menu", closed::add));
    player.setOnline(false);

    host.panels().withdrawn(player.uuid());

    assertThat(delegate.opened).isEmpty();
    assertThat(closed).hasSize(1);
  }

  @Test
  void aChestOpenedAfterWithdrawingReplacesTheContinuedSession() {
    link.capable.add(player.uuid());
    MenuSession panel = host.open(player, menu("Menu", (MenuClick click) -> { }));
    link.capable.remove(player.uuid());
    host.panels().withdrawn(player.uuid());

    MenuSession chest = host.open(player, menu("Other", (MenuClick click) -> { }));

    assertThat(host.current(player)).isSameAs(chest);
    assertThat(panel.isOpen()).isFalse();
  }

  @Test
  void aFailedSendFallsBackToTheChest() {
    link.capable.add(player.uuid());
    link.failing = true;
    ChestMenu menu = menu("Menu", (MenuClick click) -> { });

    MenuSession session = host.open(player, menu);

    assertThat(delegate.opened).containsExactly(menu);
    assertThat(host.current(player)).isSameAs(session).isSameAs(delegate.session);
  }

  @Test
  void closeAllClosesPanelsAndChests() {
    link.capable.add(player.uuid());
    List<MenuSession> closed = new ArrayList<>();
    host.open(player, closing("Menu", closed::add));

    host.closeAll();

    assertThat(closed).hasSize(1);
    assertThat(delegate.closedAll).isTrue();
  }

  @Test
  void hintsReachTheTiles() {
    link.capable.add(player.uuid());
    ChestMenu menu = ChestMenu.builder("Menu", 1)
        .set(0, new GuiElement("toggle").setMaterial(Id.minecraft("lime_dye")).setName("On")
            .setHint(MenuHint.toggle(true)).onLeftClick((MenuClick click) -> { }).button())
        .set(1, new GuiElement("back").setMaterial(Id.minecraft("arrow")).setName("Back")
            .setHint(MenuHint.navigation("back")).button())
        .set(2, MenuButton.display(STONE).withHint(MenuHint.destructive("Delete")))
        .build();

    host.open(player, menu);

    List<PanelTile> tiles = ((ServerFrame.PanelOpen) link.frames.get(0)).panel().tiles();
    assertThat(tiles.get(0).hint()).isEqualTo(TileHint.of(HintKind.TOGGLE, "ON"));
    assertThat(tiles.get(1).hint()).isEqualTo(TileHint.of(HintKind.NAVIGATION, "back"));
    assertThat(tiles.get(2).hint()).isEqualTo(TileHint.of(HintKind.DESTRUCTIVE, "Delete"));
  }

  @Test
  void iconsCarryModelGlintAndAmount() {
    MenuIcon icon = MenuIcon.of(Id.minecraft("paper"), "Paper", List.of()).withAmount(7).withGlint(true).withItemModel(Id.of("adapt", "gui/back")).withCustomModelData(42);

    PanelView view = PanelViews.view(3, 0, ChestMenu.builder("T", 1).set(0, MenuButton.display(icon)).build());

    PanelTile tile = view.tiles().get(0);
    assertThat(tile.icon()).isEqualTo(new IconRef("minecraft:paper", 42, "adapt:gui/back", null));
    assertThat(tile.amount()).isEqualTo(7);
    assertThat(tile.glint()).isTrue();
  }

  @Test
  void oversizedTextIsCutToTheFrameLimits() throws Exception {
    String huge = "§a" + "x".repeat(FrameLimits.MAX_TEXT_BYTES);
    List<String> lore = new ArrayList<>(Collections.nCopies(FrameLimits.MAX_LINES * 2, "y".repeat(4000)));
    lore.add(0, huge);
    ChestMenu.Builder builder = ChestMenu.builder(huge, 6);
    for (int slot = 0; slot < 54; slot++) {
      builder.set(slot, MenuButton.display(MenuIcon.of(Id.minecraft("stone"), huge, lore))
          .withHint(MenuHint.navigation(huge)));
    }

    PanelView view = PanelViews.view(1, 0, builder.build());
    byte[] encoded = FrameCodec.encodeServer(new ServerFrame.PanelOpen(view), ClientProtocol.VERSION);

    assertThat(encoded.length).isLessThanOrEqualTo(FrameLimits.MAX_S2C_BYTES);
    assertThat(view.title()).hasSizeLessThanOrEqualTo(FrameLimits.MAX_TEXT_BYTES).startsWith("§a");
    assertThat(view.tiles()).hasSize(54);
    assertThat(view.tiles().get(0).lore()).hasSizeLessThanOrEqualTo(FrameLimits.MAX_LINES);
    assertThat(FrameCodec.decodeServer(encoded, ClientProtocol.VERSION)).isEqualTo(new ServerFrame.PanelOpen(view));
  }

  @Test
  void clipNeverSplitsACharacterOrAColourCode() {
    assertThat(PanelViews.clip("ab§c", 3)).isEqualTo("ab");
    assertThat(PanelViews.clip("aéé", 4)).isEqualTo("aé");
    assertThat(PanelViews.clip("short", 100)).isEqualTo("short");
    assertThat(PanelViews.clip(null, 10)).isEmpty();
  }

  @Test
  void skinnedStorageSendsItsSkinFrameBeforeThePlainWindowOpens() {
    link.skins.add(player.uuid());
    List<String> order = new ArrayList<>();
    delegate.onOpen = () -> order.add("open after " + link.frames.size() + " frames");
    MenuSkin skin = MenuSkin.storage("test:bag", "crafting", 3);

    StorageView storage = host.openStorage(player, "Backpack", 27, skin, null);

    assertThat(storage.size()).isEqualTo(delegate.storage.size());
    assertThat(host.currentStorage(player)).isSameAs(storage);
    assertThat(order).containsExactly("open after 1 frames");
    SkinView view = ((ServerFrame.SkinOpen) link.frames.get(0)).skin();
    assertThat(view.rows()).isEqualTo(3);
    assertThat(view.skin()).isEqualTo(skin);
    assertThat(view.fields()).isEmpty();
    assertThat(delegate.passedSkins).containsExactly((Object) null);
  }

  @Test
  void aNineSlotStorageSendsItsDispenserSkinAndStillOpensTheNineSlotWindow() {
    link.skins.add(player.uuid());
    List<String> order = new ArrayList<>();
    delegate.onOpen = () -> order.add("open after " + link.frames.size() + " frames");
    MenuSkin skin = MenuSkin.dispenserStorage("test:bag", "crafting");

    StorageView storage = host.openStorage(player, "Backpack", 9, skin, null);

    assertThat(host.currentStorage(player)).isSameAs(storage);
    assertThat(order).containsExactly("open after 1 frames");
    SkinView view = ((ServerFrame.SkinOpen) link.frames.get(0)).skin();
    assertThat(view.rows()).isEqualTo(3);
    assertThat(view.skin()).isEqualTo(skin);
    assertThat(delegate.passedSkins).containsExactly((Object) null);
    assertThat(delegate.storageSizes).containsExactly(9);
  }

  @Test
  void aSkinnedStorageReskinsInPlaceUnderItsOwnSkinIdAndClosesAsItself() {
    link.skins.add(player.uuid());
    List<StorageView> closed = new ArrayList<>();
    StorageView storage = host.openStorage(player, "Backpack", 27, MenuSkin.storage("test:bag", "crafting", 3), closed::add);
    MenuSkin counted = MenuSkin.builder("test:bag", "crafting").note("1/27").build();

    storage.reskin(counted);
    storage.reskin(counted);
    delegate.storageClose.accept(delegate.storage);

    assertThat(host.drawsSkins(player)).isTrue();
    assertThat(link.frames).hasSize(2);
    SkinView opened = ((ServerFrame.SkinOpen) link.frames.get(0)).skin();
    SkinView updated = ((ServerFrame.SkinUpdate) link.frames.get(1)).skin();
    assertThat(updated.skinId()).isEqualTo(opened.skinId());
    assertThat(updated.rows()).isEqualTo(3);
    assertThat(updated.skin()).isEqualTo(counted);
    assertThat(closed).containsExactly(storage);
    assertThat(host.currentStorage(player)).isSameAs(delegate.storage);
  }

  @Test
  void aPlainStorageNeitherReskinsNorDrawsSkins() {
    StorageView storage = host.openStorage(player, "Backpack", 27, MenuSkin.storage("test:bag", "crafting", 3), null);

    storage.reskin(MenuSkin.builder("test:bag", "crafting").note("1/27").build());

    assertThat(host.drawsSkins(player)).isFalse();
    assertThat(link.frames).isEmpty();
    assertThat(storage).isSameAs(delegate.storage);
  }

  @Test
  void storageWithoutSkinsOrWithASkinOffItsWindowsGridGetsNoFrameAndPassesItsSkinOn() {
    MenuSkin skin = MenuSkin.storage("test:bag", "crafting", 3);
    MenuSkin dispenser = MenuSkin.dispenserStorage("test:bag", "crafting");
    host.openStorage(player, "Backpack", 27, skin, null);
    host.openStorage(player, "Backpack", 9, dispenser, null);

    link.skins.add(player.uuid());
    MenuSkin chestRow = MenuSkin.storage("test:bag", "crafting", 1);
    host.openStorage(player, "Backpack", 9, chestRow, null);
    host.openStorage(player, "Backpack", 27, null, null);
    host.openStorage(player, "Backpack", 20, skin, null);

    assertThat(link.frames).isEmpty();
    assertThat(delegate.passedSkins).containsExactly(skin, dispenser, chestRow, null, skin);
    assertThat(delegate.storageSizes).containsExactly(27, 9, 9, 27, 20);
  }

  private static final WindowLook LOOK = new WindowLook("test:remote", "rift", Id.minecraft("chest"));

  @Test
  void aRemoteChestGetsTheKitSkinForItsRowCountBeforeItOpensUndressed() {
    link.skins.add(player.uuid());
    delegate.containerWindow = HostMenus.ContainerWindow.chest(6);
    List<String> order = new ArrayList<>();
    delegate.onOpen = () -> order.add("open after " + link.frames.size() + " frames");

    host.openContainer(player, mock(BlockRef.class), "Rift Access", LOOK);

    assertThat(order).containsExactly("open after 1 frames");
    SkinView view = ((ServerFrame.SkinOpen) link.frames.get(0)).skin();
    assertThat(view.rows()).isEqualTo(6);
    assertThat(view.skin()).isEqualTo(MenuSkin.storage("test:remote", "rift", 6));
    assertThat(delegate.passedSkins).containsExactly((Object) null);
    assertThat(delegate.titles).containsExactly("Rift Access");
  }

  @Test
  void hopperDispenserAndEnderChestWindowsGetTheSkinOfTheirOwnGrid() {
    link.skins.add(player.uuid());
    delegate.containerWindow = HostMenus.ContainerWindow.HOPPER;
    host.openContainer(player, mock(BlockRef.class), "Rift Access", LOOK);
    delegate.containerWindow = HostMenus.ContainerWindow.DISPENSER;
    host.openContainer(player, mock(BlockRef.class), "Rift Access", LOOK);
    host.openEnderChest(player, "Rift Ender Chest", LOOK);

    assertThat(link.frames).extracting((ServerFrame frame) -> ((ServerFrame.SkinOpen) frame).skin().skin())
        .containsExactly(SkinPlan.Window.HOPPER.skin("test:remote", "rift"), MenuSkin.dispenserStorage("test:remote", "rift"),
            MenuSkin.storage("test:remote", "rift", 3));
    assertThat(link.frames).extracting((ServerFrame frame) -> ((ServerFrame.SkinOpen) frame).skin().rows())
        .containsExactly(1, 3, 3);
    assertThat(delegate.passedSkins).containsExactly(null, null, null);
  }

  @Test
  void stationWindowsGetNoSkinFrameAndSkinClientsGetThemUndressed() {
    link.skins.add(player.uuid());
    delegate.containerWindow = HostMenus.ContainerWindow.STATION;

    host.openContainer(player, mock(BlockRef.class), "Pocket Stand", LOOK);
    assertThat(host.openStation(player, CraftingStation.LOOM, "Portable Loom", LOOK)).isTrue();

    assertThat(link.frames).isEmpty();
    assertThat(delegate.passedSkins).containsExactly(null, null);
    assertThat(delegate.stations).containsExactly(CraftingStation.LOOM);
    assertThat(delegate.titles).containsExactly("Pocket Stand", "Portable Loom");
  }

  @Test
  void clientsWithoutSkinsAndPlainLooksPassTheLookOnWithoutAFrame() {
    delegate.containerWindow = HostMenus.ContainerWindow.chest(3);
    host.openContainer(player, mock(BlockRef.class), "Rift Access", LOOK);
    host.openStation(player, CraftingStation.ANVIL, "Portable Anvil", LOOK);
    host.openEnderChest(player, "Rift Ender Chest", LOOK);
    link.skins.add(player.uuid());
    host.openContainer(player, mock(BlockRef.class), "Chest", null);

    assertThat(link.frames).isEmpty();
    assertThat(delegate.passedSkins).containsExactly(LOOK, LOOK, LOOK, null);
  }

  @Test
  void everyDressedWindowThatOpensGetsTheKitHeaderWithItsDistance() {
    List<FxArgs> headers = new ArrayList<>();
    AdaptPorts.install(ScreenPort.class, new ScreenPort() {
      @Override
      public boolean hud(PlayerRef viewer, Id widget, FxArgs args) {
        if (widget.equals(HudWidgets.MENU_HEADER)) {
          headers.add(args);
        }
        return true;
      }
    });
    try (MockedEngine engine = new MockedEngine(mock(AdaptCore.class))) {
      FakeWorld world = (FakeWorld) player.location().world();
      host.openContainer(player, world.blockAt(0, 64, 30), "Pocket Stand", LOOK);
      host.openStation(player, CraftingStation.ANVIL, "Portable Anvil", LOOK);
      host.openEnderChest(player, "Rift Ender Chest", LOOK);
      host.openContainer(player, world.blockAt(0, 64, 30), "Chest", null);
      delegate.containerInventory = null;
      host.openContainer(player, world.blockAt(0, 64, 30), "Pocket Stand", LOOK);
    } finally {
      AdaptPorts.uninstall(ScreenPort.class);
    }

    assertThat(headers).hasSize(3);
    assertThat(headers).allMatch((FxArgs args) -> args.text(HudWidgets.KIT, "").equals("rift")
        && Id.minecraft("chest").equals(args.id(HudWidgets.ICON_ID, null)));
    assertThat(headers.get(0).number(HudWidgets.VALUE, 0D)).isBetween(29D, 31D);
    assertThat(headers.get(1).number(HudWidgets.VALUE, -1D)).isZero();
  }

  @Test
  void aRemoteAnvilUsesItsRealSourceAndPortableAndCrossWorldAnvilsHaveNoDistance() {
    List<FxArgs> headers = new ArrayList<>();
    AdaptPorts.install(ScreenPort.class, new ScreenPort() {
      @Override
      public boolean hud(PlayerRef viewer, Id widget, FxArgs args) {
        headers.add(args);
        return true;
      }
    });
    WindowLook anvil = new WindowLook("kinetics:station", "kinetics", Id.minecraft("anvil"));
    FakeWorld world = (FakeWorld) player.location().world();
    BlockRef source = world.blockAt(1, 65, 7);
    try (MockedEngine engine = new MockedEngine(mock(AdaptCore.class))) {
      assertThat(host.openStation(player, CraftingStation.ANVIL, "Long Arm Study", anvil, source)).isTrue();
      assertThat(host.openStation(player, CraftingStation.ANVIL, "Portable Anvil", anvil)).isTrue();
      assertThat(host.openStation(player, CraftingStation.ANVIL, "Other World", anvil,
          new FakeWorld("other").blockAt(1, 65, 7))).isTrue();
    } finally {
      AdaptPorts.uninstall(ScreenPort.class);
    }

    assertThat(delegate.stations).containsExactly(CraftingStation.ANVIL, CraftingStation.ANVIL, CraftingStation.ANVIL);
    assertThat(headers).extracting(args -> args.id(HudWidgets.ICON_ID, null)).containsExactly(anvil.icon(), anvil.icon(), anvil.icon());
    assertThat(headers).extracting(args -> args.number(HudWidgets.VALUE, -1D))
        .containsExactly(player.location().distance(source.center()), 0D, 0D);
  }

  @Test
  void aHeaderThatFailsStillOpensEveryWindow() {
    ThrowingPresentation.install(ScreenPort.class);
    try (MockedEngine engine = new MockedEngine(mock(AdaptCore.class))) {
      FakeWorld world = (FakeWorld) player.location().world();
      assertThat(host.openContainer(player, world.blockAt(0, 64, 30), "Pocket Stand", LOOK)).isNotNull();
      assertThat(host.openStation(player, CraftingStation.ANVIL, "Portable Anvil", LOOK)).isTrue();
      assertThat(host.openEnderChest(player, "Rift Ender Chest", LOOK)).isNotNull();
    } finally {
      AdaptPorts.uninstall(ScreenPort.class);
    }

    assertThat(delegate.titles).containsExactly("Pocket Stand", "Portable Anvil", "Rift Ender Chest");
  }

  @Test
  void skinnedMenusOpenAsARealChestAfterTheSkinFrame() {
    link.capable.add(player.uuid());
    link.skins.add(player.uuid());
    List<String> order = new ArrayList<>();
    ChestMenu menu = skinned("Golem", 2, (MenuClick click) -> { }).build();
    delegate.onOpen = () -> order.add("open after " + link.frames.size() + " frames");

    MenuSession session = host.open(player, menu);

    assertThat(order).containsExactly("open after 1 frames");
    SkinView view = ((ServerFrame.SkinOpen) link.frames.get(0)).skin();
    assertThat(view.rows()).isEqualTo(2);
    assertThat(view.skin().panels()).isEqualTo(menu.skin().panels());
    assertThat(view.skin().cells()).containsEntry(4, MenuSkin.Cell.of(MenuSkin.Role.SOCKET)).hasSize(1);
    assertThat(delegate.opened).hasSize(1);
    assertThat(host.current(player)).isSameAs(session);
    assertThat(session.menu()).isSameAs(menu);
    assertThat(session.isOpen()).isTrue();
  }

  @Test
  void skinnedMenusTakeTheChestPathEvenWithoutAFreeInventory() {
    link.capable.add(player.uuid());
    link.skins.add(player.uuid());

    host.open(player, skinned("Roster", 1, (MenuClick click) -> { }).build());

    assertThat(link.frames).noneMatch((ServerFrame frame) -> frame instanceof ServerFrame.PanelOpen);
    assertThat(delegate.opened).hasSize(1);
  }

  @Test
  void panelOnlyClientsKeepThePanelForSkinnedMenus() {
    link.capable.add(player.uuid());

    host.open(player, skinned("Roster", 1, (MenuClick click) -> { }).build());

    assertThat(link.frames).singleElement().isInstanceOf(ServerFrame.PanelOpen.class);
    assertThat(delegate.opened).isEmpty();
  }

  @Test
  void clientsWithoutSkinsGetThePlainChestWithoutAFrame() {
    host.open(player, skinned("Roster", 1, (MenuClick click) -> { }).build());

    assertThat(link.frames).isEmpty();
    assertThat(delegate.opened).hasSize(1);
  }

  @Test
  void clicksAndCloseCallbacksSeeTheSkinnedSession() {
    link.skins.add(player.uuid());
    List<MenuSession> seen = new ArrayList<>();
    ChestMenu menu = skinned("Golem", 1, (MenuClick click) -> seen.add(click.session()))
        .onClose(seen::add).build();
    MenuSession session = host.open(player, menu);

    ChestMenu chestMenu = delegate.opened.get(0);
    chestMenu.button(4).action().click(new MenuClick(player, delegate.session, 4, ClickKind.LEFT));
    session.close();

    assertThat(seen).containsExactly(session, session);
    assertThat(session.isOpen()).isFalse();
    assertThat(host.current(player)).isNull();
  }

  @Test
  void updatesSendTheSkinOnlyWhenItChanged() {
    link.skins.add(player.uuid());
    MenuSession session = host.open(player, skinned("Golem", 1, (MenuClick click) -> { }).build());

    session.update(skinned("Golem", 1, (MenuClick click) -> { }).build());
    assertThat(link.frames).hasSize(1);

    ChestMenu changed = skinned("Golem", 1, (MenuClick click) -> { })
        .skin(MenuSkin.builder("test:golem", "golemancy").label(0, 0, 3, "Idle", MenuSkin.Tone.IDLE, MenuSkin.Align.LEFT)
            .build()).build();
    session.update(changed);

    assertThat(link.frames).hasSize(2);
    SkinView update = ((ServerFrame.SkinUpdate) link.frames.get(1)).skin();
    assertThat(update.skinId()).isEqualTo(((ServerFrame.SkinOpen) link.frames.get(0)).skin().skinId());
    assertThat(update.skin().labels()).singleElement().extracting(MenuSkin.Label::text).isEqualTo("Idle");
    assertThat(delegate.session.menu().skin()).isEqualTo(changed.skin());
  }

  @Test
  void reopeningAnOpenSkinnedChestOfTheSameTitleUpdatesItsSkinInPlace() {
    link.skins.add(player.uuid());
    MenuSession first = host.open(player, skinned("Node", 1, (MenuClick click) -> { }).build());
    ChestMenu tagged = skinned("Node", 1, (MenuClick click) -> { })
        .skin(MenuSkin.builder("test:golem", "golemancy").cell(4, MenuSkin.Cell.of(MenuSkin.Role.STORE)).build()).build();

    MenuSession second = host.open(player, tagged);

    assertThat(second).isSameAs(first);
    assertThat(link.frames).hasSize(2);
    SkinView update = ((ServerFrame.SkinUpdate) link.frames.get(1)).skin();
    assertThat(update.skinId()).isEqualTo(((ServerFrame.SkinOpen) link.frames.get(0)).skin().skinId());
    assertThat(update.skin().cells()).containsEntry(4, MenuSkin.Cell.of(MenuSkin.Role.STORE));
    assertThat(second.menu()).isSameAs(tagged);

    host.open(player, skinned("Golem", 1, (MenuClick click) -> { }).build());
    assertThat(link.frames.get(2)).isInstanceOf(ServerFrame.SkinOpen.class);
    assertThat(first.isOpen()).isFalse();
  }

  @Test
  void fieldsCarryTheirTextAndTypedTextReachesTheHint() {
    link.skins.add(player.uuid());
    List<String> typed = new ArrayList<>();
    ChestMenu menu = ChestMenu.builder("Node", 1)
        .set(2, new MenuButton(STONE, (MenuClick click) -> { }, MenuHint.text("ore",
            (MenuClick context, String text) -> typed.add(text + "@" + context.slot())), null))
        .skin(MenuSkin.builder("test:node", "golemancy").field(2, 0, 4).build()).build();
    host.open(player, menu);

    SkinView view = ((ServerFrame.SkinOpen) link.frames.get(0)).skin();
    assertThat(view.fields()).singleElement().extracting(SkinView.SkinField::value).isEqualTo("ore");

    host.panels().skinInput(player.uuid(), new ClientFrame.SkinInput(view.skinId(), 2, "logs"));
    host.panels().skinInput(player.uuid(), new ClientFrame.SkinInput(view.skinId() + 1, 2, "stale"));
    host.panels().skinInput(player.uuid(), new ClientFrame.SkinInput(view.skinId(), 3, "no field"));

    assertThat(typed).containsExactly("logs@2");
  }

  @Test
  void typedTextAfterTheChestClosedIsDropped() {
    link.skins.add(player.uuid());
    List<String> typed = new ArrayList<>();
    ChestMenu menu = ChestMenu.builder("Node", 1)
        .set(2, new MenuButton(STONE, (MenuClick click) -> { }, MenuHint.text("", (MenuClick context, String text) ->
            typed.add(text)), null))
        .skin(MenuSkin.builder("test:node", "golemancy").field(2, 0, 4).build()).build();
    MenuSession session = host.open(player, menu);
    int id = ((ServerFrame.SkinOpen) link.frames.get(0)).skin().skinId();
    session.close();

    host.panels().skinInput(player.uuid(), new ClientFrame.SkinInput(id, 2, "late"));

    assertThat(typed).isEmpty();
  }

  @Test
  void skinFramesSurviveTheCodec() throws Exception {
    MenuSkin skin = MenuSkin.builder("golemancy:golem", "golemancy")
        .panel(new MenuSkin.Panel(1, 0, 3, 1, "Cores", MenuSkin.Tone.WARNING))
        .label(5, 0, 4, "Working", MenuSkin.Tone.ACTIVE, MenuSkin.Align.RIGHT)
        .cell(1, 0, new MenuSkin.Cell(MenuSkin.Role.SOCKET, MenuSkin.Tone.WARNING, "core"))
        .cell(13, MenuSkin.Cell.of(MenuSkin.Role.STORE))
        .field(0, 1, 5).build();
    SkinView view = new SkinView(9, 2, skin, List.of(new SkinView.SkinField(skin.fields().get(0), "ore")));

    assertThat(FrameCodec.decodeServer(FrameCodec.encodeServer(new ServerFrame.SkinOpen(view), ClientProtocol.VERSION), ClientProtocol.VERSION))
        .isEqualTo(new ServerFrame.SkinOpen(view));
    assertThat(FrameCodec.decodeServer(FrameCodec.encodeServer(new ServerFrame.SkinUpdate(view), ClientProtocol.VERSION), ClientProtocol.VERSION))
        .isEqualTo(new ServerFrame.SkinUpdate(view));
    assertThat(FrameCodec.decodeClient(FrameCodec.encodeClient(new ClientFrame.SkinInput(9, 9, "logs"))))
        .isEqualTo(new ClientFrame.SkinInput(9, 9, "logs"));
  }

  private static ChestMenu.Builder skinned(String title, int rows, MenuAction action) {
    return ChestMenu.builder(title, rows).set(4, new MenuButton(STONE, action))
        .skin(MenuSkin.builder("test:golem", "golemancy").panel(0, 0, 3, 1, "Cores")
            .cell(4, MenuSkin.Cell.of(MenuSkin.Role.SOCKET)).build());
  }

  private int openedId() {
    return ((ServerFrame.PanelOpen) link.frames.get(0)).panel().sessionId();
  }

  private static ChestMenu menu(String title, MenuAction action) {
    return ChestMenu.builder(title, 1).set(4, new MenuButton(STONE, action)).build();
  }

  private static ChestMenu closing(String title, Consumer<MenuSession> onClose) {
    return ChestMenu.builder(title, 1).set(4, MenuButton.display(STONE)).onClose(onClose).build();
  }

  private static final class RecordingLink implements PanelLink {
    private final Set<UUID> capable = new HashSet<>();
    private final Set<UUID> themed = new HashSet<>();
    private final Set<UUID> skins = new HashSet<>();
    private final List<ServerFrame> frames = new ArrayList<>();
    private boolean failing;

    @Override
    public boolean themed(UUID viewer) {
      return themed.contains(viewer);
    }

    @Override
    public boolean capable(UUID viewer) {
      return capable.contains(viewer);
    }

    @Override
    public boolean skins(UUID viewer) {
      return skins.contains(viewer);
    }

    @Override
    public boolean send(UUID viewer, ServerFrame frame) {
      if (failing) {
        return false;
      }
      frames.add(frame);
      return true;
    }
  }

  /** Chest host with the replace and close semantics of the platform hosts. */
  private static final class FakeHost implements HostMenus {
    private final List<ChestMenu> opened = new ArrayList<>();
    private final Map<UUID, Chest> open = new HashMap<>();
    private final StorageView storage = new StorageView() {
      @Override
      public PlayerRef viewer() {
        return null;
      }

      @Override
      public InventoryRef inventory() {
        return null;
      }

      @Override
      public int size() {
        return 27;
      }

      @Override
      public boolean isOpen() {
        return true;
      }

      @Override
      public void close() {
        if (storageOpen) {
          storageOpen = false;
          if (storageClose != null) {
            storageClose.accept(this);
          }
        }
      }
    };
    private boolean storageOpen;
    private Chest session;
    private boolean closedAll;
    private Runnable onOpen = () -> { };
    private final List<Object> passedSkins = new ArrayList<>();
    private final List<Integer> storageSizes = new ArrayList<>();
    private ContainerWindow containerWindow;
    private InventoryRef containerInventory = mock(InventoryRef.class);
    private final List<String> titles = new ArrayList<>();
    private final List<CraftingStation> stations = new ArrayList<>();
    private Consumer<StorageView> storageClose;

    @Override
    public MenuSession open(PlayerRef viewer, ChestMenu menu) {
      onOpen.run();
      opened.add(menu);
      Chest previous = open.get(viewer.uuid());
      Chest chest = new Chest(viewer, menu);
      open.put(viewer.uuid(), chest);
      session = chest;
      if (previous != null) {
        previous.finish();
      }
      return chest;
    }

    @Override
    public MenuSession current(PlayerRef viewer) {
      return open.get(viewer.uuid());
    }

    @Override
    public void closeAll() {
      closedAll = true;
      for (Chest chest : new ArrayList<>(open.values())) {
        chest.close();
      }
    }

    @Override
    public StorageView openStorage(PlayerRef viewer, String title, int size, Consumer<StorageView> onClose) {
      onOpen.run();
      storageSizes.add(size);
      storageClose = onClose;
      storageOpen = true;
      return storage;
    }

    @Override
    public StorageView openStorage(PlayerRef viewer, String title, int size, MenuSkin skin, Consumer<StorageView> onClose) {
      passedSkins.add(skin);
      return openStorage(viewer, title, size, onClose);
    }

    @Override
    public InventoryRef openContainer(PlayerRef viewer, BlockRef block, String title, WindowLook look) {
      onOpen.run();
      passedSkins.add(look);
      titles.add(title);
      return containerInventory;
    }

    @Override
    public boolean openStation(PlayerRef viewer, CraftingStation station, String title, WindowLook look) {
      passedSkins.add(look);
      stations.add(station);
      titles.add(title);
      return true;
    }

    @Override
    public InventoryRef openEnderChest(PlayerRef viewer, String title, WindowLook look) {
      passedSkins.add(look);
      titles.add(title);
      return containerInventory;
    }

    @Override
    public ContainerWindow containerWindow(BlockRef block) {
      return containerWindow;
    }

    @Override
    public StorageView currentStorage(PlayerRef viewer) {
      return storageOpen ? storage : null;
    }

    private final class Chest implements MenuSession {
      private final PlayerRef viewer;
      private ChestMenu menu;
      private boolean closed;

      private Chest(PlayerRef viewer, ChestMenu menu) {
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
        return !closed && open.get(viewer.uuid()) == this;
      }

      @Override
      public void update(ChestMenu next) {
        menu = next;
      }

      @Override
      public void close() {
        if (isOpen()) {
          open.remove(viewer.uuid());
          finish();
        }
      }

      private void finish() {
        if (closed) {
          return;
        }
        closed = true;
        if (menu.onClose() != null) {
          menu.onClose().accept(this);
        }
      }
    }
  }
}

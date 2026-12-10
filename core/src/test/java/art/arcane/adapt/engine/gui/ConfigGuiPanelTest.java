package art.arcane.adapt.engine.gui;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.SchedulerForwarding;
import art.arcane.adapt.client.protocol.HintKind;
import art.arcane.adapt.client.protocol.PanelLayout;
import art.arcane.adapt.client.protocol.PanelPaging;
import art.arcane.adapt.client.protocol.PanelTile;
import art.arcane.adapt.client.protocol.PanelView;
import art.arcane.adapt.client.protocol.TileRole;
import art.arcane.adapt.client.server.panel.PanelViews;
import art.arcane.adapt.api.internal.MenuPrompts;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHost;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.scheduling.Tasks;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ConfigGuiPanelTest extends AdaptTestBase {
  private PlayerRef player;
  private MenuHost menus;

  @BeforeEach
  void setUpViewer() {
    player = mock(PlayerRef.class, Answers.RETURNS_MOCKS);
    lenient().when(player.uuid()).thenReturn(UUID.randomUUID());
    lenient().when(player.isOp()).thenReturn(true);
    lenient().when(player.isOnline()).thenReturn(true);
    lenient().when(core.getPlatform().host().items()).thenReturn(mock(ItemOps.class, Answers.RETURNS_MOCKS));
    menus = core.getPlatform().menus();
    lenient().when(menus.open(any(PlayerRef.class), any(ChestMenu.class))).thenReturn(mock(MenuSession.class));
  }

  @Test
  void generalSettingsBecomeAFormWithControlsPerType() {
    ChestMenu menu = open("core.$general");
    PanelView view = PanelViews.view(1, 0, menu);

    assertThat(view.layout()).isEqualTo(PanelLayout.FORM);
    assertThat(view.breadcrumb()).containsExactly("Configure Adapt", "Core");
    PanelTile toggle = tile(view, "core.metrics");
    assertThat(toggle.role()).isEqualTo(TileRole.SETTING);
    assertThat(toggle.hint().kind()).isEqualTo(HintKind.TOGGLE);
    assertThat(toggle.name()).doesNotContain("[Boolean]");
    assertThat(toggle.actions()).extracting(action -> action.click()).containsExactly(ClickKind.LEFT);
    assertThat(toggle.shownDescription()).noneMatch(line -> line.contains("Left click"));
    assertThat(toggle.lore()).anyMatch(line -> line.contains("Left click: toggle"));
    for (PanelTile tile : view.tiles()) {
      if (tile.hint() != null && tile.hint().kind() == HintKind.NUMBER) {
        assertThat(tile.hint().typed()).isTrue();
        assertThat(tile.hint().step()).isNotNull();
      }
      if (tile.hint() != null && tile.hint().kind() == HintKind.CHOICE) {
        assertThat(tile.hint().options()).contains(tile.hint().value());
      }
    }
    assertThat(view.tiles()).anyMatch(tile -> tile.hint() != null && tile.hint().kind() == HintKind.NUMBER);
    assertThat(view.tiles()).anyMatch(tile -> tile.hint() != null && tile.hint().kind() == HintKind.TEXT);
    assertThat(view.tiles()).filteredOn(tile -> tile.role() == TileRole.DECORATION).isNotEmpty()
        .allMatch(tile -> tile.name().isBlank());
  }

  @Test
  void rootIndexIsAListOfNavigationRows() {
    ChestMenu menu = open("");
    PanelView view = PanelViews.view(1, 0, menu);

    assertThat(view.layout()).isEqualTo(PanelLayout.LIST);
    assertThat(view.breadcrumb()).isEmpty();
    assertThat(view.paging()).isEqualTo(new PanelPaging(0, 1, 3));
    List<PanelTile> rows = view.tiles().stream().filter(tile -> tile.role() == TileRole.NAVIGATION).toList();
    assertThat(rows).hasSize(3).allMatch(tile -> tile.shownDescription().size() == 1);
    assertThat(rows).extracting(PanelTile::slot).containsExactlyInAnyOrder(12, 13, 14);

    assertThat(menu.rows()).isEqualTo(3);
    assertThat(menu.button(4).icon().type()).isEqualTo(Id.minecraft("book"));
    assertThat(menu.button(20).icon().type()).isEqualTo(Id.minecraft("knowledge_book"));
    for (int slot : new int[]{18, 21, 22, 23}) {
      assertThat(menu.button(slot).icon().name()).isBlank();
      assertThat(menu.button(slot).clickable()).isFalse();
    }
    for (int slot : new int[]{9, 10, 11, 15, 16, 17}) {
      assertThat(menu.button(slot)).isNull();
    }
  }

  @Test
  void aSectionKeepsBackAndItsHeadersInTheFrameSlots() {
    ChestMenu menu = open("core.$general");
    int footer = (menu.rows() - 1) * 9;

    assertThat(menu.button(4).icon().type()).isEqualTo(Id.minecraft("book"));
    assertThat(menu.button(footer + 2).icon().type()).isEqualTo(Id.minecraft("knowledge_book"));
    MenuButton back = menu.button(footer);
    assertThat(back.icon().type()).isEqualTo(Id.minecraft("arrow"));
    assertThat(back.clickable()).isTrue();
    assertThat(PanelViews.chromeTarget(PanelViews.view(1, 0, menu).tiles().stream()
        .filter((PanelTile tile) -> tile.slot() == footer).findFirst().orElseThrow())).isEqualTo("back");
  }

  @Test
  void chestRenderingKeepsTheClickInstructions() {
    ChestMenu menu = open("core.$general");
    MenuButton toggle = button(menu, "core.metrics");

    assertThat(toggle.clickable()).isTrue();
    assertThat(toggle.icon().lore()).anyMatch(line -> line.contains("Left click: toggle"));
    assertThat(toggle.icon().name()).contains("[Boolean]");
    for (Map.Entry<Integer, MenuButton> entry : menu.buttons().entrySet()) {
      if (entry.getValue().hint() != null && entry.getValue().hint().kind() == art.arcane.adapt.platform.menu.MenuHint.Kind.NUMBER) {
        assertThat(entry.getValue().icon().lore()).anyMatch(line -> line.contains("Left click: edit"))
            .noneMatch(line -> line.contains("chat"));
      }
    }
  }

  @Test
  void typedValuesFromThePanelApplyWithoutAChatSession() {
    ChestMenu menu = open("core.$general");
    MenuButton number = numberButton(menu);

    try (MockedStatic<ConfigGui> gui = mockStatic(ConfigGui.class, Answers.CALLS_REAL_METHODS)) {
      gui.when(() -> ConfigGui.confirmAndApply(any(PlayerRef.class), anyString(), anyInt(), anyString(), any()))
          .then(invocation -> null);
      number.hint().input().input(new MenuClick(player, mock(MenuSession.class), 0, ClickKind.OTHER), "7");
      gui.verify(() -> ConfigGui.confirmAndApply(eq(player), eq("core.$general"), eq(0), anyString(), any()));
    }
    verify(player, never()).closeInventory();
  }

  @Test
  void invalidTypedValuesAreRefusedWithAMessage() {
    ChestMenu menu = open("core.$general");
    MenuButton number = numberButton(menu);

    try (MockedStatic<ConfigGui> gui = mockStatic(ConfigGui.class, Answers.CALLS_REAL_METHODS)) {
      gui.when(() -> ConfigGui.confirmAndApply(any(PlayerRef.class), anyString(), anyInt(), anyString(), any()))
          .then(invocation -> null);
      number.hint().input().input(new MenuClick(player, mock(MenuSession.class), 0, ClickKind.OTHER), "not a number");
      gui.verify(() -> ConfigGui.confirmAndApply(any(PlayerRef.class), anyString(), anyInt(), anyString(), any()), never());
    }
    verify(player, atLeastOnce()).sendActionBar(anyString());
    verify(player, never()).sendMessage(anyString());
  }

  @Test
  void vanillaClicksAskThroughTheDialogAndApplyTheAnswer() {
    ChestMenu menu = open("core.$general");
    MenuButton number = numberButton(menu);
    List<Consumer<String>> answers = new ArrayList<>();
    AdaptPorts.install(MenuPrompts.class, new Prompts((PlayerRef viewer) -> false, () -> dialogs(answers), null));

    try (MockedStatic<ConfigGui> gui = mockStatic(ConfigGui.class, Answers.CALLS_REAL_METHODS)) {
      gui.when(() -> ConfigGui.confirmAndApply(any(PlayerRef.class), anyString(), anyInt(), anyString(), any()))
          .then(invocation -> null);
      number.action().click(new MenuClick(player, mock(MenuSession.class), 0, ClickKind.LEFT));
      answers.getLast().accept("not a number");
      assertThat(answers).hasSize(2);
      answers.getLast().accept("7");
      gui.verify(() -> ConfigGui.confirmAndApply(eq(player), eq("core.$general"), eq(0), anyString(), any()));
    } finally {
      AdaptPorts.uninstall(MenuPrompts.class);
    }
    verify(player, never()).closeInventory();
  }

  @Test
  void aNativeClickNeverReachesChatAndShowsThePageAgain() {
    ChestMenu menu = open("core.$general");
    MenuButton number = numberButton(menu);
    AdaptPorts.install(MenuPrompts.class, new Prompts((PlayerRef viewer) -> true, () -> null, null));
    int before = mockingDetails(menus).getInvocations().size();

    try (MockedStatic<Tasks> tasks = SchedulerForwarding.mockTasks()) {
      tasks.when(Tasks::isFoliaThreading).thenReturn(false);
      tasks.when(Tasks::isPrimaryThread).thenReturn(true);
      number.action().click(new MenuClick(player, mock(MenuSession.class), 0, ClickKind.LEFT));
    } finally {
      AdaptPorts.uninstall(MenuPrompts.class);
    }
    assertThat(mockingDetails(menus).getInvocations().size()).isGreaterThan(before);
    verify(player, never()).sendMessage(anyString());
    verify(player, never()).closeInventory();
  }

  @Test
  void numberStepsFollowTheValueType() {
    assertThat(ConfigGui.numberStep(int.class, 5)).isEqualTo(1D);
    assertThat(ConfigGui.numberStep(double.class, 0.25D)).isEqualTo(0.01D);
    assertThat(ConfigGui.numberStep(double.class, 2.5D)).isEqualTo(0.1D);
    assertThat(ConfigGui.numberStep(Double.class, 40D)).isEqualTo(1D);
  }

  @Test
  void breadcrumbsNameEveryPageAbove() {
    assertThat(ConfigGui.breadcrumb("")).isEmpty();
    assertThat(ConfigGui.breadcrumb("adaptations.$skills.agility")).containsExactly("Configure Adapt", "Adaptations");
    assertThat(ConfigGui.breadcrumb("core.gui")).containsExactly("Configure Adapt", "Core");
  }

  @Test
  void closingAPageReopensItsParentWhenNothingReplacedIt() {
    assertThat(reopensAfterClose(false)).isEqualTo(1);
  }

  @Test
  void closingAPageLeavesAWindowOpenedOutsideTheMenuHostAlone() {
    assertThat(reopensAfterClose(true)).isZero();
  }

  private int reopensAfterClose(boolean otherWindowOpen) {
    List<MenuSession> sessions = new ArrayList<>();
    when(menus.open(any(PlayerRef.class), any(ChestMenu.class))).thenAnswer(invocation -> {
      MenuSession session = mock(MenuSession.class);
      ChestMenu opened = invocation.getArgument(1);
      lenient().when(session.menu()).thenReturn(opened);
      lenient().when(session.isOpen()).thenReturn(true);
      sessions.add(session);
      return session;
    });
    ChestMenu menu = open("core.$general");
    MenuSession shown = sessions.get(sessions.size() - 1);
    when(menus.current(player)).thenReturn(null);
    when(player.hasOpenContainer()).thenReturn(otherWindowOpen);
    int before = sessions.size();
    try (MockedStatic<Tasks> tasks = SchedulerForwarding.mockTasks()) {
      tasks.when(Tasks::isFoliaThreading).thenReturn(false);
      tasks.when(Tasks::isPrimaryThread).thenReturn(true);
      tasks.when(() -> Tasks.runEntity(any(EntityRef.class), any(Runnable.class), anyInt())).then(invocation -> {
        invocation.<Runnable>getArgument(1).run();
        return true;
      });
      menu.onClose().accept(shown);
    }
    return sessions.size() - before;
  }

  private ChestMenu open(String path) {
    try (MockedStatic<Tasks> tasks = SchedulerForwarding.mockTasks()) {
      tasks.when(Tasks::isFoliaThreading).thenReturn(false);
      tasks.when(Tasks::isPrimaryThread).thenReturn(true);
      ConfigGui.open(player, path, 0);
    }
    ArgumentCaptor<ChestMenu> captor = ArgumentCaptor.forClass(ChestMenu.class);
    verify(menus, atLeastOnce()).open(eq(player), captor.capture());
    return captor.getValue();
  }

  private static MenuPrompts dialogs(List<Consumer<String>> answers) {
    return new MenuPrompts() {
      @Override
      public boolean available(PlayerRef viewer) {
        return true;
      }

      @Override
      public void text(PlayerRef viewer, String title, String current, int maxLength, Consumer<String> answer, Runnable cancelled) {
        answers.add(answer);
      }

      @Override
      public void number(PlayerRef viewer, String title, double current, Double min, Double max, Double step,
                         DoubleConsumer answer, Runnable cancelled) {
        throw new AssertionError("numbers are typed as text");
      }

      @Override
      public void choice(PlayerRef viewer, String title, List<String> options, int current, IntConsumer answer,
                         Runnable cancelled) {
        throw new AssertionError("no choice prompts");
      }
    };
  }

  private static PanelTile tile(PanelView view, String path) {
    return view.tiles().stream().filter(tile -> tile.lore().stream().anyMatch(line -> line.endsWith(path)))
        .findFirst().orElseThrow(() -> new AssertionError("no tile for " + path));
  }

  private static MenuButton button(ChestMenu menu, String path) {
    return menu.buttons().values().stream().filter(button -> button.icon().lore().stream().anyMatch(line -> line.endsWith(path)))
        .findFirst().orElseThrow(() -> new AssertionError("no button for " + path));
  }

  private static MenuButton numberButton(ChestMenu menu) {
    return menu.buttons().values().stream()
        .filter(button -> button.hint() != null && button.hint().kind() == art.arcane.adapt.platform.menu.MenuHint.Kind.NUMBER)
        .findFirst().orElseThrow(() -> new AssertionError("no number setting"));
  }
}

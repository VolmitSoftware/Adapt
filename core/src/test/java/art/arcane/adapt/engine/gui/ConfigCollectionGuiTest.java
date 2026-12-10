package art.arcane.adapt.engine.gui;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.SchedulerForwarding;
import art.arcane.adapt.client.protocol.HintKind;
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
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuHost;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.util.common.inventorygui.GuiSessions;
import art.arcane.adapt.util.common.scheduling.Tasks;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.LinkedHashMap;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ConfigCollectionGuiTest extends AdaptTestBase {
  private static final String WORLDS = "core.blacklistedWorlds";
  private static final String MULTIPLIERS = "core.permissionXpMultipliers.multipliers";

  private final Dialogs dialogs = new Dialogs();
  private final List<Object> saved = new ArrayList<>();
  private PlayerRef player;
  private MenuHost menus;
  private List<String> worlds;
  private MockedStatic<ConfigGui> gui;

  @BeforeEach
  void setUp() {
    player = mock(PlayerRef.class, Answers.RETURNS_MOCKS);
    lenient().when(player.uuid()).thenReturn(UUID.randomUUID());
    lenient().when(player.isOp()).thenReturn(true);
    lenient().when(player.isOnline()).thenReturn(true);
    lenient().when(core.getPlatform().host().items()).thenReturn(mock(ItemOps.class, Answers.RETURNS_MOCKS));
    menus = core.getPlatform().menus();
    lenient().when(menus.open(any(PlayerRef.class), any(ChestMenu.class))).thenReturn(mock(MenuSession.class));
    worlds = AdaptConfig.get().blacklistedWorlds;
    AdaptConfig.get().blacklistedWorlds = List.of("world_a", "world_b");
    AdaptPorts.install(MenuPrompts.class, new Prompts((PlayerRef viewer) -> false, () -> dialogs, null));
    gui = mockStatic(ConfigGui.class, Answers.CALLS_REAL_METHODS);
    gui.when(() -> ConfigGui.applyAndSave(any(PlayerRef.class), anyString(), any())).thenAnswer(invocation -> {
      saved.add(invocation.getArgument(2));
      return true;
    });
  }

  @AfterEach
  void tearDown() {
    gui.close();
    AdaptPorts.uninstall(MenuPrompts.class);
    AdaptConfig.get().blacklistedWorlds = worlds;
  }

  @Test
  void aListSettingOpensItsEntriesFromTheSection() {
    ChestMenu section = open(() -> ConfigGui.open(player, "core.$general", 0));
    MenuButton setting = button(section, WORLDS);
    assertThat(setting.icon().lore()).noneMatch(line -> line.contains("Read-only"));
    PanelTile tile = PanelViews.view(1, 0, section).tiles().stream()
        .filter((PanelTile candidate) -> candidate.lore().stream().anyMatch(line -> line.endsWith(WORLDS)))
        .findFirst().orElseThrow();
    assertThat(tile.role()).isEqualTo(TileRole.NAVIGATION);

    ChestMenu entries = open(() -> setting.action().click(click(ClickKind.LEFT)));

    assertThat(names(entries)).contains("#1", "#2");
    MenuButton first = entry(entries, "#1");
    assertThat(first.hint().kind()).isEqualTo(MenuHint.Kind.TEXT);
    assertThat(first.hint().value()).isEqualTo("world_a");
    assertThat(first.icon().lore()).anyMatch(line -> line.contains("Right click: remove"));
    assertThat(add(entries).hint().kind()).isEqualTo(MenuHint.Kind.TEXT);
  }

  @Test
  void aHotloadRefreshKeepsEscapeOnTheSectionThePlayerCameFrom() {
    List<MenuSession> sessions = new ArrayList<>();
    when(menus.open(any(PlayerRef.class), any(ChestMenu.class))).thenAnswer(invocation -> {
      MenuSession session = mock(MenuSession.class);
      ChestMenu opened = invocation.getArgument(1);
      lenient().when(session.menu()).thenReturn(opened);
      lenient().when(session.isOpen()).thenReturn(true);
      sessions.add(session);
      return session;
    });
    when(menus.current(player)).thenAnswer(invocation -> sessions.isEmpty() ? null : sessions.get(sessions.size() - 1));
    ChestMenu general = open(() -> ConfigGui.open(player, "core.$general", 0));
    open(() -> button(general, WORLDS).action().click(click(ClickKind.LEFT)));
    String tag = GuiSessions.snapshot().get(player.uuid()).getTag();

    ChestMenu refreshed = open(() -> ConfigGui.reopenFromTag(player, tag));
    assertThat(names(refreshed)).contains("#1", "#2");
    MenuSession shown = sessions.get(sessions.size() - 1);
    when(menus.current(player)).thenReturn(null);
    try (MockedStatic<Tasks> tasks = SchedulerForwarding.mockTasks()) {
      tasks.when(Tasks::isFoliaThreading).thenReturn(false);
      tasks.when(Tasks::isPrimaryThread).thenReturn(true);
      tasks.when(() -> Tasks.runEntity(any(EntityRef.class), any(Runnable.class), anyInt())).then(invocation -> {
        invocation.<Runnable>getArgument(1).run();
        return true;
      });
      refreshed.onClose().accept(shown);
    }

    ChestMenu escaped = sessions.get(sessions.size() - 1).menu();
    assertThat(escaped).isNotSameAs(refreshed);
    assertThat(escaped.title()).isEqualTo(general.title());
  }

  @Test
  void entriesEditAddAndRemoveThroughThePrompts() {
    ChestMenu entries = openWorlds();

    open(() -> entry(entries, "#2").action().click(click(ClickKind.LEFT)));
    assertThat(dialogs.current).isEqualTo("world_b");
    open(() -> dialogs.answer.accept("world_c"));
    open(() -> add(entries).action().click(click(ClickKind.LEFT)));
    open(() -> dialogs.answer.accept("world_d"));
    open(() -> entry(entries, "#1").action().click(click(ClickKind.RIGHT)));

    assertThat(saved).containsExactly(List.of("world_a", "world_c"), List.of("world_a", "world_b", "world_d"),
        List.of("world_b"));
    verify(player, never()).closeInventory();
  }

  @Test
  void nativeFieldsTypeValuesStraightIn() {
    ChestMenu entries = openWorlds();

    open(() -> entry(entries, "#1").hint().input().input(click(ClickKind.OTHER), "world_z"));
    open(() -> add(entries).hint().input().input(click(ClickKind.OTHER), "world_n"));

    assertThat(saved).containsExactly(List.of("world_z", "world_b"), List.of("world_a", "world_b", "world_n"));
    assertThat(dialogs.shown).isZero();
  }

  @Test
  void cancellingAPromptShowsTheEntriesAgainUnchanged() {
    ChestMenu entries = openWorlds();

    open(() -> entry(entries, "#1").action().click(click(ClickKind.LEFT)));
    ChestMenu again = open(() -> dialogs.cancelled.run());

    assertThat(saved).isEmpty();
    assertThat(names(again)).contains("#1", "#2");
  }

  @Test
  void longListsPageAndTheEntryCountStays() {
    List<String> many = new ArrayList<>();
    for (int index = 0; index < 40; index++) {
      many.add("w" + index);
    }
    AdaptConfig.get().blacklistedWorlds = many;
    ChestMenu first = openWorlds();
    assertThat(names(first)).contains("#1", "#36").doesNotContain("#37");
    PanelView view = PanelViews.view(1, 0, first);
    assertThat(view.paging().pages()).isEqualTo(2);
    assertThat(view.paging().total()).isEqualTo(40);

    MenuButton next = first.button((first.rows() - 1) * 9 + 5);
    ChestMenu second = open(() -> next.action().click(click(ClickKind.LEFT)));

    assertThat(names(second)).contains("#37", "#40").doesNotContain("#1");
  }

  @Test
  void mapsListKeysWithTypedValuesAndAddKeysAtTheDefault() throws ReflectiveOperationException {
    ConfigGui.FieldValue setting = ConfigGui.fieldAt(MULTIPLIERS);
    Object section = ConfigGui.fieldAt("core.permissionXpMultipliers").value();
    Object before = setting.value();
    Map<String, Double> values = new LinkedHashMap<>();
    values.put("adapt.vip", 1.5D);
    setting.field().set(section, values);
    try {
      ChestMenu entries = open(() -> ConfigCollectionGui.open(player, MULTIPLIERS, "core.permissionXpMultipliers", 0, 0));
      MenuButton vip = entry(entries, "adapt.vip");
      assertThat(vip.hint().kind()).isEqualTo(MenuHint.Kind.NUMBER);
      assertThat(PanelViews.view(1, 0, entries).tiles().stream()
          .filter((PanelTile tile) -> tile.hint() != null && tile.hint().kind() == HintKind.NUMBER)).hasSize(1);

      open(() -> vip.hint().input().input(click(ClickKind.OTHER), "2"));
      open(() -> add(entries).hint().input().input(click(ClickKind.OTHER), "adapt.mvp"));

      assertThat(saved).containsExactly(Map.of("adapt.vip", 2D), Map.of("adapt.vip", 1.5D, "adapt.mvp", 0D));
    } finally {
      setting.field().set(section, before);
    }
  }

  @Test
  void invalidTypedValuesAskAgain() throws ReflectiveOperationException {
    ConfigGui.FieldValue setting = ConfigGui.fieldAt(MULTIPLIERS);
    Object section = ConfigGui.fieldAt("core.permissionXpMultipliers").value();
    Object before = setting.value();
    setting.field().set(section, new LinkedHashMap<>(Map.of("adapt.vip", 1.5D)));
    try {
      ChestMenu entries = open(() -> ConfigCollectionGui.open(player, MULTIPLIERS, "core.permissionXpMultipliers", 0, 0));
      entry(entries, "adapt.vip").action().click(click(ClickKind.LEFT));
      dialogs.answer.accept("lots");

      assertThat(dialogs.shown).isEqualTo(2);
      assertThat(saved).isEmpty();
      verify(player, atLeastOnce()).sendActionBar(anyString());
      verify(player, never()).sendMessage(anyString());
    } finally {
      setting.field().set(section, before);
    }
  }

  private ChestMenu openWorlds() {
    return open(() -> ConfigCollectionGui.open(player, WORLDS, "core.$general", 0, 0));
  }

  private ChestMenu open(Runnable action) {
    try (MockedStatic<Tasks> tasks = SchedulerForwarding.mockTasks()) {
      tasks.when(Tasks::isFoliaThreading).thenReturn(false);
      tasks.when(Tasks::isPrimaryThread).thenReturn(true);
      action.run();
    }
    ArgumentCaptor<ChestMenu> captor = ArgumentCaptor.forClass(ChestMenu.class);
    verify(menus, atLeastOnce()).open(eq(player), captor.capture());
    return captor.getValue();
  }

  private MenuClick click(ClickKind kind) {
    return new MenuClick(player, mock(MenuSession.class), 0, kind);
  }

  private static List<String> names(ChestMenu menu) {
    List<String> names = new ArrayList<>();
    for (MenuButton button : menu.buttons().values()) {
      names.add(button.icon().name().replaceAll("§.", ""));
    }
    return names;
  }

  private static MenuButton entry(ChestMenu menu, String name) {
    return menu.buttons().values().stream()
        .filter((MenuButton button) -> button.icon().name().replaceAll("§.", "").equals(name))
        .findFirst().orElseThrow(() -> new AssertionError("no entry " + name));
  }

  private static MenuButton add(ChestMenu menu) {
    return menu.buttons().values().stream()
        .filter((MenuButton button) -> button.icon().name().contains("Add entry"))
        .findFirst().orElseThrow(() -> new AssertionError("no add button"));
  }

  private static MenuButton button(ChestMenu menu, String path) {
    return menu.buttons().values().stream()
        .filter((MenuButton button) -> button.icon().lore().stream().anyMatch(line -> line.endsWith(path)))
        .findFirst().orElseThrow(() -> new AssertionError("no button for " + path));
  }

  private static final class Dialogs implements MenuPrompts {
    private int shown;
    private String current;
    private Consumer<String> answer;
    private Runnable cancelled;

    @Override
    public boolean available(PlayerRef viewer) {
      return true;
    }

    @Override
    public void text(PlayerRef viewer, String title, String current, int maxLength, Consumer<String> answer, Runnable cancelled) {
      shown++;
      this.current = current;
      this.answer = answer;
      this.cancelled = cancelled;
    }

    @Override
    public void number(PlayerRef viewer, String title, double current, Double min, Double max, Double step,
                       DoubleConsumer answer, Runnable cancelled) {
      throw new AssertionError("no number prompts");
    }

    @Override
    public void choice(PlayerRef viewer, String title, List<String> options, int current, IntConsumer answer,
                       Runnable cancelled) {
      throw new AssertionError("no choice prompts");
    }
  }
}

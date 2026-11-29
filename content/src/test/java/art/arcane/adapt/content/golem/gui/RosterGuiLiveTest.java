package art.arcane.adapt.content.golem.gui;

import art.arcane.adapt.engine.addon.GolemData;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.client.protocol.PanelLayout;
import art.arcane.adapt.client.protocol.PanelTile;
import art.arcane.adapt.client.protocol.PanelView;
import art.arcane.adapt.client.protocol.TileRole;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemRoster;
import art.arcane.adapt.content.golem.GolemVitals;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RosterGuiLiveTest extends AdaptTestBase {
  private static final UUID VIEWER = UUID.fromString("00000000-0000-0000-0000-0000000000f1");
  private static final UUID WORLD_ID = UUID.fromString("00000000-0000-0000-0000-0000000000f2");
  private static final UUID FIRST = UUID.fromString("00000000-0000-0000-0000-0000000000f3");
  private static final UUID SECOND = UUID.fromString("00000000-0000-0000-0000-0000000000f4");
  private static final UUID THIRD = UUID.fromString("00000000-0000-0000-0000-0000000000f5");

  private final ManualScheduler scheduler = new ManualScheduler();
  private final GolemRoster roster = new GolemRoster();
  private final AtomicReference<Double> health = new AtomicReference<>(20D);
  private final AtomicInteger blockX = new AtomicInteger(10);
  private final AtomicBoolean online = new AtomicBoolean(true);
  private final AtomicBoolean dataLoaded = new AtomicBoolean(true);
  private final Map<GolemWindow, AtomicBoolean> visibility = new IdentityHashMap<>();
  private final List<Consumer<GolemWindow>> closeCallbacks = new ArrayList<>();
  private MockedConstruction<GolemWindow> windows;
  private MockedStatic<GolemTheme> themes;
  private MockedStatic<AdaptApi> scheduling;
  private final AdaptScheduler adaptScheduler = mock(AdaptScheduler.class);
  private MockedStatic<GolemVitals> vitals;
  private MockedStatic<GolemancyRuntime> runtime;
  private PlayerRef player;

  @BeforeEach
  void setUp() {
    GolemData.declare();
    WorldRef world = mock(WorldRef.class);
    lenient().when(world.name()).thenReturn("world");
    MobRef golem = mock(MobRef.class);
    lenient().when(golem.isValid()).thenReturn(true);
    lenient().when(golem.world()).thenReturn(world);
    lenient().when(golem.health()).thenAnswer(invocation -> health.get());
    lenient().when(golem.location()).thenAnswer(invocation -> new Loc(world, blockX.get(), 64, 0));
    GolemHandle handle = mock(GolemHandle.class);
    lenient().when(handle.id()).thenReturn(FIRST);
    lenient().when(handle.isRetired()).thenReturn(false);
    lenient().when(handle.entity()).thenReturn(golem);
    GolemRegistry registry = mock(GolemRegistry.class);
    lenient().when(registry.loadedOf(VIEWER)).thenReturn(List.of(handle));
    roster.add(new GolemRoster.Binding(FIRST, GolemBody.IRON, GolemCoreType.BREAKER, WORLD_ID, 0L, 0L));
    roster.add(new GolemRoster.Binding(SECOND, GolemBody.COPPER, GolemCoreType.LUMBER, WORLD_ID, 0L, 0L));
    PlayerData data = mock(PlayerData.class);
    lenient().when(data.section(GolemRoster.section())).thenReturn(roster);
    AdaptPlayer adaptPlayer = mock(AdaptPlayer.class);
    lenient().when(adaptPlayer.getData()).thenReturn(data);
    AdaptServer server = mock(AdaptServer.class);
    lenient().when(server.getOnlineAdaptPlayer(VIEWER)).thenAnswer(invocation -> dataLoaded.get() ? adaptPlayer : null);
    lenient().when(core.getAdaptServer()).thenReturn(server);
    player = mock(PlayerRef.class);
    lenient().when(player.uuid()).thenReturn(VIEWER);
    lenient().when(player.isOnline()).thenAnswer(invocation -> online.get());
    lenient().when(player.world()).thenReturn(world);

    scheduling = mockStatic(AdaptApi.class, CALLS_REAL_METHODS);
    scheduling.when(AdaptApi::scheduler).thenReturn(adaptScheduler);
    scheduler.install(adaptScheduler);
    when(adaptScheduler.isTickThread()).thenReturn(true);
    themes = mockStatic(GolemTheme.class, invocation -> "element".equals(invocation.getMethod().getName())
        ? new GolemElement(invocation.getArgument(0))
        : null);
    vitals = mockStatic(GolemVitals.class);
    vitals.when(() -> GolemVitals.maxHealth(any())).thenReturn(20D);
    runtime = mockStatic(GolemancyRuntime.class);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    windows = mockConstruction(GolemWindow.class, (window, context) -> {
      AtomicBoolean visible = new AtomicBoolean(true);
      visibility.put(window, visible);
      lenient().when(window.isVisible()).thenAnswer(invocation -> visible.get());
      lenient().doAnswer(invocation -> {
        scheduler.expect(player, "window close");
        visible.set(false);
        return null;
      }).when(window).close();
      lenient().when(window.open()).thenAnswer(invocation -> {
        for (Map.Entry<GolemWindow, AtomicBoolean> other : visibility.entrySet()) {
          if (other.getKey() != window) {
            other.getValue().set(false);
          }
        }
        return window;
      });
      lenient().when(window.onClosed(any())).thenAnswer(invocation -> {
        closeCallbacks.add(invocation.getArgument(0));
        return window;
      });
    });
  }

  @AfterEach
  void tearDown() {
    windows.close();
    runtime.close();
    vitals.close();
    themes.close();
    scheduling.close();
  }

  @Test
  void aRosterThatNeverChangesIsNeverRedrawn() {
    openAndDraw();

    scheduler.advance(LiveRefresh.POLL_TICKS * 50);

    assertThat(windows.constructed()).hasSize(1);
    assertThat(scheduler.pending()).isEqualTo(1);
  }

  @Test
  void aGolemThatLosesHealthRedrawsTheRosterInPlace() {
    openAndDraw();
    health.set(15D);

    scheduler.advance(LiveRefresh.POLL_TICKS);

    assertThat(windows.constructed()).hasSize(2);
    assertThat(scheduler.pending()).as("only the redrawn roster keeps polling").isEqualTo(1);
    assertThat(scheduler.violations()).isEmpty();
  }

  @Test
  void healthThatKeepsTheShownValueDoesNotRedraw() {
    openAndDraw();
    health.set(19.5D);

    scheduler.advance(LiveRefresh.POLL_TICKS * 5);

    assertThat(windows.constructed()).hasSize(1);
  }

  @Test
  void aGolemThatWalksToAnotherBlockRedrawsTheRoster() {
    openAndDraw();
    blockX.set(11);

    scheduler.advance(LiveRefresh.POLL_TICKS);

    assertThat(windows.constructed()).hasSize(2);
  }

  @Test
  void aGolemThatIsPackedRedrawsTheRoster() {
    openAndDraw();
    roster.transition(FIRST, GolemRoster.Status.ACTIVE, GolemRoster.Status.PACKED);

    scheduler.advance(LiveRefresh.POLL_TICKS);

    assertThat(windows.constructed()).hasSize(2);
  }

  @Test
  void aNewlyBoundGolemRedrawsTheRoster() {
    openAndDraw();
    roster.add(new GolemRoster.Binding(THIRD, GolemBody.FROST, GolemCoreType.GUARDIAN, WORLD_ID, 0L, 0L));

    scheduler.advance(LiveRefresh.POLL_TICKS);

    assertThat(windows.constructed()).hasSize(2);
  }

  @Test
  void aRedrawnRosterKeepsTheSamePage() {
    openAndDraw();
    health.set(15D);
    scheduler.advance(LiveRefresh.POLL_TICKS);
    health.set(14D);

    scheduler.advance(LiveRefresh.POLL_TICKS);

    assertThat(windows.constructed()).hasSize(3);
    assertThat(scheduler.pending()).isEqualTo(1);
  }

  @Test
  void closingTheRosterStopsTheRefresh() {
    openAndDraw();
    GolemWindow window = windows.constructed().getFirst();
    closeCallbacks.getFirst().accept(window);
    health.set(15D);

    scheduler.advance(LiveRefresh.POLL_TICKS * 20);

    assertThat(windows.constructed()).hasSize(1);
    assertThat(scheduler.pending()).isZero();
  }

  @Test
  void aPlayerWhoQuitsStopsTheRefresh() {
    openAndDraw();
    online.set(false);
    health.set(15D);

    scheduler.advance(LiveRefresh.POLL_TICKS * 20);

    assertThat(windows.constructed()).hasSize(1);
    assertThat(scheduler.pending()).isZero();
  }

  @Test
  void aPlayerWhoseDataUnloadedClosesTheRoster() {
    openAndDraw();
    GolemWindow window = windows.constructed().getFirst();
    dataLoaded.set(false);

    scheduler.advance(LiveRefresh.POLL_TICKS);

    verify(window).close();
    assertThat(scheduler.pending()).isZero();
  }

  @Test
  void aRosterReplacedByAnotherMenuStopsTheRefresh() {
    openAndDraw();
    visibility.get(windows.constructed().getFirst()).set(false);
    health.set(15D);

    scheduler.advance(LiveRefresh.POLL_TICKS * 20);

    verify(windows.constructed().getFirst(), never()).close();
    assertThat(windows.constructed()).hasSize(1);
    assertThat(scheduler.pending()).isZero();
  }

  @Test
  void nothingIsScheduledWhileNoRosterIsOpen() {
    scheduler.advance(LiveRefresh.POLL_TICKS * 100);

    assertThat(scheduler.pending()).isZero();
    assertThat(windows.constructed()).isEmpty();
  }

  @Test
  void aViewOfOnePageIgnoresChangesToGolemsOnTheOtherPage() {
    GolemRoster large = new GolemRoster();
    List<UUID> ids = new ArrayList<>();
    for (int index = 0; index < 60; index++) {
      UUID id = new UUID(0L, index + 1L);
      ids.add(id);
      large.add(new GolemRoster.Binding(id, GolemBody.IRON, GolemCoreType.BREAKER, WORLD_ID, 0L, 0L));
    }
    Map<UUID, GolemHandle> none = Map.of();
    RosterGui.RosterView before = RosterGui.view(player, RosterGui.entries(large), none, 0, false, false, false);

    large.transition(ids.getLast(), GolemRoster.Status.ACTIVE, GolemRoster.Status.PACKED);
    RosterGui.RosterView afterLastPacked = RosterGui.view(player, RosterGui.entries(large), none, 0, false, false, false);
    large.transition(ids.getFirst(), GolemRoster.Status.ACTIVE, GolemRoster.Status.PACKED);
    RosterGui.RosterView afterFirstPacked = RosterGui.view(player, RosterGui.entries(large), none, 0, false, false, false);

    assertThat(before.rows()).hasSize(45);
    assertThat(afterLastPacked).isEqualTo(before);
    assertThat(afterFirstPacked).isNotEqualTo(before);
  }

  @Test
  void theRosterIsAPagedListOfGolemsWithTheirStateAsValue() {
    openAndDraw();

    PanelView view = MenuReplay.view(windows.constructed().getFirst());

    assertThat(view.layout()).isEqualTo(PanelLayout.LIST);
    assertThat(view.paging().page()).isZero();
    assertThat(view.paging().pages()).isEqualTo(1);
    assertThat(view.paging().total()).isEqualTo(2);
    List<PanelTile> golems = view.tiles().stream().filter(tile -> tile.role() == TileRole.ENTRY).toList();
    assertThat(golems).hasSize(2);
    String locate = Text.key("adapt.golemancy.roster.locate").resolve();
    String active = Text.key("adapt.golemancy.status.active").resolve();
    for (PanelTile golem : golems) {
      assertThat(golem.value()).isEqualTo(active);
      assertThat(golem.lore()).contains("§8" + locate);
      assertThat(golem.description()).isNotEmpty().doesNotContain("§8" + locate);
      assertThat(golem.description()).allMatch(golem.lore()::contains);
      assertThat(MenuReplay.actions(golem)).containsEntry(ClickKind.LEFT, locate);
      if (MenuReplay.actions(golem).containsKey(ClickKind.SHIFT_RIGHT)) {
        assertThat(MenuReplay.actions(golem)).containsEntry(ClickKind.SHIFT_RIGHT, Text.key("adapt.golemancy.roster.release").resolve());
      }
    }
  }

  @Test
  void theRosterSkinTonesEachGolemTileByItsStatus() {
    roster.transition(SECOND, GolemRoster.Status.ACTIVE, GolemRoster.Status.PACKED);
    openAndDraw();
    GolemWindow window = windows.constructed().getFirst();

    assertThat(MenuReplay.skin(window).id()).isEqualTo(RosterGui.SKIN);
    assertThat(MenuReplay.cell(window, -4, 0)).isEqualTo(new MenuSkin.Cell(MenuSkin.Role.BUTTON, MenuSkin.Tone.ACTIVE, ""));
    assertThat(MenuReplay.cell(window, -3, 0)).isEqualTo(new MenuSkin.Cell(MenuSkin.Role.BUTTON, MenuSkin.Tone.IDLE, ""));
    assertThat(MenuReplay.skin(window).labels()).isEmpty();
  }

  @Test
  void eachRosterStatusHasItsOwnTone() {
    assertThat(RosterGui.statusTone(GolemRoster.Status.ACTIVE)).isEqualTo(MenuSkin.Tone.ACTIVE);
    assertThat(RosterGui.statusTone(GolemRoster.Status.PACKED)).isEqualTo(MenuSkin.Tone.IDLE);
    assertThat(RosterGui.statusTone(GolemRoster.Status.SHATTERED)).isEqualTo(MenuSkin.Tone.BROKEN);
    assertThat(RosterGui.statusTone(GolemRoster.Status.MISSING)).isEqualTo(MenuSkin.Tone.WARNING);
  }

  @Test
  void anEmptyRosterIsALabelInSkinnedViews() {
    roster.remove(FIRST);
    roster.remove(SECOND);
    openAndDraw();
    GolemWindow window = windows.constructed().getFirst();

    assertThat(MenuReplay.cell(window, 0, 0)).isEqualTo(MenuSkin.Cell.of(MenuSkin.Role.NONE));
    assertThat(MenuReplay.skin(window).labels()).singleElement().satisfies(label -> {
      assertThat(label.column()).isZero();
      assertThat(label.width()).isEqualTo(9);
      assertThat(label.text()).isEqualTo(Text.key("adapt.golemancy.roster.empty").resolve());
    });
  }

  private void openAndDraw() {
    RosterGui.open(player, 0);
    scheduler.advance(0);
    assertThat(windows.constructed()).hasSize(1);
    assertThat(scheduler.pending()).as("one pending poll after the first draw").isEqualTo(1);
    verify(windows.constructed().getFirst(), never()).close();
  }
}

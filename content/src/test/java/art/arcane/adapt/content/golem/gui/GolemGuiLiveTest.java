package art.arcane.adapt.content.golem.gui;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.client.protocol.HintKind;
import art.arcane.adapt.client.protocol.PanelLayout;
import art.arcane.adapt.client.protocol.PanelTile;
import art.arcane.adapt.client.protocol.PanelView;
import art.arcane.adapt.client.protocol.TileRole;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemEquipmentSlot;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMastery;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.GolemRuneEffects;
import art.arcane.adapt.content.golem.GolemRuneLayout;
import art.arcane.adapt.content.golem.GolemRuneType;
import art.arcane.adapt.content.golem.GolemRunes;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemStats;
import art.arcane.adapt.content.golem.GolemTestItems;
import art.arcane.adapt.content.golem.GolemVitals;
import art.arcane.adapt.content.golem.GolemWorkStatus;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.item.GolemItemKind;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ArmorStats;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.InventoryShift;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuIcon;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GolemGuiLiveTest extends AdaptTestBase {
  private static final UUID VIEWER = UUID.fromString("00000000-0000-0000-0000-0000000000e1");
  private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-0000000000e2");
  private static final UUID WORLD = UUID.fromString("00000000-0000-0000-0000-0000000000e3");
  private static final GolemRuneLayout LAYOUT = new GolemRuneLayout(2, List.of(1, 2), 3, List.of(1, 2, 3), Set.of());
  private static final GolemRuneLayout BONE_LAYOUT = new GolemRuneLayout(3, List.of(1, 1, 3, 5), 2, List.of(1, 3, 5), Set.of());
  private static final int RUNE_ROW = GolemGui.RUNE_ROW;
  private static final int CARRIED_ROW = GolemGui.CARRIED_ROW;
  private static final int EQUIPMENT_ROW = GolemGui.EQUIPMENT_ROW;
  private static final int CARRIED_FIRST = GolemGui.LEFT_EDGE;
  private static final int HEADER_ROW = GolemGui.HEADER_ROW;
  private static final int ACTION_ROW = GolemGui.ACTION_ROW;

  private static final GolemMastery.Twins TWINS = new GolemMastery.Twins() {
    @Override
    public int maxTwins(UUID owner, GolemHandle handle) {
      return Integer.MAX_VALUE;
    }

    @Override
    public int freeTwins() {
      return 2;
    }

    @Override
    public double secondCoreSpeed() {
      return 0.75D;
    }
  };

  private final ManualScheduler scheduler = new ManualScheduler();
  private final AtomicReference<GolemBody> body = new AtomicReference<>(GolemBody.IRON);
  private final AtomicReference<Map<GolemEquipmentSlot, String>> equipment = new AtomicReference<>(Map.of());
  private final PlayerInventoryRef inventory = mock(PlayerInventoryRef.class);
  private final AtomicReference<List<String>> carried = new AtomicReference<>(List.of("cobblestone-12", "oak_log-4"));
  private final AtomicReference<List<GolemCoreType>> cores = new AtomicReference<>(List.of(GolemCoreType.BREAKER));
  private final AtomicReference<List<GolemRune>> runes = new AtomicReference<>(List.of());
  private final AtomicReference<GolemMode> mode = new AtomicReference<>(GolemMode.WORK);
  private final AtomicReference<Double> health = new AtomicReference<>(20D);
  private final AtomicInteger essence = new AtomicInteger();
  private final AtomicLong tasks = new AtomicLong(4L);
  private final AtomicBoolean combatOff = new AtomicBoolean();
  private final AtomicBoolean valid = new AtomicBoolean(true);
  private final AtomicBoolean retired = new AtomicBoolean();
  private final AtomicBoolean online = new AtomicBoolean(true);
  private final AtomicInteger stateReads = new AtomicInteger();
  private final Map<GolemWindow, AtomicBoolean> visibility = new IdentityHashMap<>();
  private final List<Consumer<GolemWindow>> closeCallbacks = new ArrayList<>();
  private MockedConstruction<GolemWindow> windows;
  private MockedStatic<GolemTheme> themes;
  private MockedStatic<AdaptApi> scheduling;
  private final AdaptScheduler adaptScheduler = mock(AdaptScheduler.class);
  private MockedStatic<GolemItems> items;
  private MockedStatic<GolemRunes> runeEffects;
  private MockedStatic<GolemVitals> vitals;
  private MockedStatic<HudStatus> hud;
  private MobRef golem;
  private PlayerRef player;
  private GolemHandle handle;
  private CrookGestures<GolemHandle> gestures;

  @BeforeEach
  @SuppressWarnings("unchecked")
  void setUp() {
    golem = mock(MobRef.class);
    lenient().when(golem.isValid()).thenAnswer(invocation -> valid.get());
    lenient().when(golem.health()).thenAnswer(invocation -> health.get());
    player = mock(PlayerRef.class);
    lenient().when(player.uuid()).thenReturn(VIEWER);
    lenient().when(player.isOnline()).thenAnswer(invocation -> online.get());
    GolemState.Stats stats = mock(GolemState.Stats.class);
    lenient().when(stats.tasks()).thenAnswer(invocation -> tasks.get());
    GolemState state = mock(GolemState.class);
    lenient().when(state.body()).thenAnswer(invocation -> body.get());
    lenient().when(state.cores()).thenAnswer(invocation -> cores.get());
    lenient().when(state.primaryCore()).thenAnswer(invocation -> cores.get().getFirst());
    lenient().when(state.runes()).thenAnswer(invocation -> runes.get());
    lenient().when(state.mode()).thenAnswer(invocation -> mode.get());
    lenient().when(state.combatOff()).thenAnswer(invocation -> combatOff.get());
    lenient().when(state.home()).thenReturn(GolemAnchor.of(WORLD, 0, 64, 0));
    lenient().when(state.carried()).thenAnswer(invocation -> carried.get());
    lenient().when(state.equipment()).thenAnswer(invocation -> equipment.get());
    lenient().when(player.inventory()).thenReturn(inventory);
    lenient().when(inventory.addItem(any(ItemRef.class))).thenReturn(List.of());
    ItemOps itemOps = mock(ItemOps.class);
    lenient().when(AdaptCore.platform().host().items()).thenReturn(itemOps);
    lenient().when(itemOps.empty()).thenAnswer(invocation -> FakeItem.empty());
    lenient().when(itemOps.armorStats(any(ItemRef.class), any(EquipmentSlot.class))).thenReturn(ArmorStats.NONE);
    lenient().when(itemOps.decode(anyString())).thenAnswer(invocation -> stack(invocation.getArgument(0)));
    lenient().when(inventory.cursor()).thenAnswer(invocation -> FakeItem.empty());
    lenient().when(state.essencePoints()).thenAnswer(invocation -> essence.get());
    lenient().when(state.stats()).thenReturn(stats);
    handle = mock(GolemHandle.class);
    lenient().when(handle.workStatus()).thenReturn(GolemWorkStatus.WAITING);
    lenient().when(handle.entity()).thenReturn(golem);
    lenient().when(handle.owner()).thenReturn(OWNER);
    lenient().when(handle.body()).thenAnswer(invocation -> body.get());
    lenient().when(handle.id()).thenReturn(UUID.randomUUID());
    lenient().when(handle.isRetired()).thenAnswer(invocation -> retired.get());
    lenient().when(handle.state()).thenAnswer(invocation -> {
      scheduler.expect(golem, "golem state read");
      stateReads.incrementAndGet();
      return state;
    });
    doAnswer(invocation -> {
      mode.set(invocation.getArgument(0));
      return null;
    }).when(handle).setMode(any(GolemMode.class));
    lenient().doAnswer(invocation -> {
      scheduler.expect(golem, "combat change");
      combatOff.set(!invocation.<Boolean>getArgument(0));
      return true;
    }).when(handle).setCombat(anyBoolean());
    gestures = mock(CrookGestures.class);

    scheduling = mockStatic(AdaptApi.class, CALLS_REAL_METHODS);
    scheduling.when(AdaptApi::scheduler).thenReturn(adaptScheduler);
    scheduler.install(adaptScheduler);
    themes = mockStatic(GolemTheme.class, invocation -> "element".equals(invocation.getMethod().getName())
        ? new GolemElement(invocation.getArgument(0)).setMaterial(invocation.getArgument(invocation.getMethod().getParameterCount() - 2))
        : null);
    items = mockStatic(GolemItems.class);
    items.when(() -> GolemItems.core(any(GolemCoreType.class))).thenAnswer(invocation -> GolemTestItems.stack(Id.minecraft("paper"), 1));
    items.when(() -> GolemItems.rune(any(GolemRune.class))).thenAnswer(invocation -> {
      return GolemTestItems.stack(Id.minecraft("amethyst_shard"), 1);
    });
    runeEffects = mockStatic(GolemRunes.class);
    runeEffects.when(() -> GolemRunes.effects(any(GolemHandle.class))).thenReturn(GolemRuneEffects.NONE);
    runeEffects.when(() -> GolemRunes.layout(any(GolemBody.class), any(UUID.class), anyBoolean())).thenReturn(LAYOUT);
    runeEffects.when(() -> GolemRunes.layout(eq(GolemBody.BONE), any(UUID.class), anyBoolean())).thenReturn(BONE_LAYOUT);
    vitals = mockStatic(GolemVitals.class);
    vitals.when(() -> GolemVitals.maxHealth(any())).thenReturn(20D);
    hud = mockStatic(HudStatus.class);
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
        scheduler.expect(player, "window open");
        return window;
      });
      lenient().when(window.updateElement(anyInt(), anyInt(), any())).thenAnswer(invocation -> {
        scheduler.expect(player, "window update");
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
    hud.close();
    vitals.close();
    runeEffects.close();
    items.close();
    themes.close();
    scheduling.close();
  }

  @Test
  void theFirstDrawPlacesEveryElementOfTheMainPage() {
    openAndDraw();
    GolemWindow window = onlyWindow();

    verify(window, atLeastOnce()).setElement(eq(GolemGui.BODY_SLOT), eq(HEADER_ROW), any(GolemElement.class));
    verify(window).setElement(eq(GolemGui.MODE_SLOT), eq(HEADER_ROW), any(GolemElement.class));
    verify(window).setElement(eq(GolemGui.COMBAT_SLOT), eq(HEADER_ROW), any(GolemElement.class));
    verify(window).setElement(eq(GolemGui.CHANNEL_SLOT), eq(HEADER_ROW), any(GolemElement.class));
    verify(window).setElement(eq(GolemGui.HOME_SLOT), eq(HEADER_ROW), any(GolemElement.class));
    verify(window).setElement(eq(GolemGui.CHEST_SLOT), eq(HEADER_ROW), any(GolemElement.class));
    verify(window).setElement(eq(GolemGui.PRIMARY_CORE_SLOT), eq(GolemGui.CORE_ROW), any(GolemElement.class));
    verify(window).setElement(eq(GolemGui.CARRIED_TAB_SLOT), eq(ACTION_ROW), any(GolemElement.class));
    verify(window).setElement(eq(GolemGui.RELEASE_SLOT), eq(ACTION_ROW), any(GolemElement.class));
    verify(window, never()).setElement(anyInt(), eq(CARRIED_ROW), any(GolemElement.class));
    verify(window, never()).setElement(anyInt(), eq(EQUIPMENT_ROW), any(GolemElement.class));
    verify(window, never()).updateElement(anyInt(), anyInt(), any());
  }

  @Test
  void theHomeChestAndCarriedControlsAskForTheirLooks() {
    openAndDraw();

    themes.verify(() -> GolemTheme.element(eq("golem-chest"), eq(GolemGui.HOME_CHEST_LOOK), eq(Id.minecraft("chest")), any(String[].class)));
    themes.verify(() -> GolemTheme.element(eq("golem-carried"), eq(GolemGui.CARRIED_LOOK), eq(Id.minecraft("chest")), any(String[].class)));
  }

  @Test
  void aCarriedCountThatGrowsUpdatesOnlyThatSlotOfTheOpenWindow() {
    GolemWindow window = openCarriedPage();
    carried.set(List.of("cobblestone-13", "oak_log-4"));

    scheduler.advance(LiveRefresh.POLL_TICKS);

    verify(window, times(1)).updateElement(anyInt(), anyInt(), any());
    verify(window).updateElement(eq(CARRIED_FIRST), eq(CARRIED_ROW), any(GolemElement.class));
    assertThat(scheduler.violations()).isEmpty();
  }

  @Test
  void aCarriedChangeNeverReopensTheCarriedPageOrBuildsANewWindow() {
    GolemWindow window = openCarriedPage();
    carried.set(List.of("cobblestone-13", "oak_log-4"));

    scheduler.advance(LiveRefresh.POLL_TICKS * 3);

    assertThat(windows.constructed()).hasSize(2);
    verify(window, times(1)).open();
    verify(window, never()).close();
  }

  @Test
  void aNewCarriedStackFillsTheNextSlot() {
    GolemWindow window = openCarriedPage();
    carried.set(List.of("cobblestone-12", "oak_log-4", "dirt-2"));

    scheduler.advance(LiveRefresh.POLL_TICKS);

    verify(window, times(1)).updateElement(anyInt(), anyInt(), any());
    verify(window).updateElement(eq(CARRIED_FIRST + 2), eq(CARRIED_ROW), any(GolemElement.class));
  }

  @Test
  void aTakenCarriedStackClearsItsSlot() {
    GolemWindow window = openCarriedPage();
    carried.set(List.of("cobblestone-12"));

    scheduler.advance(LiveRefresh.POLL_TICKS);

    verify(window, times(1)).updateElement(anyInt(), anyInt(), any());
    verify(window).updateElement(eq(CARRIED_FIRST + 1), eq(CARRIED_ROW), eq(null));
  }

  @Test
  void carriedPastTheShownSlotsAddsTheMoreCarriedNote() {
    GolemWindow window = openCarriedPage();
    List<String> many = new ArrayList<>();
    for (int index = 0; index < 20; index++) {
      many.add("dirt-" + (index + 1));
    }
    carried.set(many);

    scheduler.advance(LiveRefresh.POLL_TICKS);

    ArgumentCaptor<GolemElement> note = ArgumentCaptor.forClass(GolemElement.class);
    verify(window).updateElement(eq(CARRIED_FIRST + 8), eq(CARRIED_ROW + 1), note.capture());
    assertThat(note.getValue().getId()).isEqualTo("golem-carried-more");
  }

  @Test
  void healthThatChangesTheShownValueUpdatesTheBodyElement() {
    openAndDraw();
    GolemWindow window = onlyWindow();
    health.set(18.2D);

    scheduler.advance(LiveRefresh.POLL_TICKS);

    verify(window, times(1)).updateElement(anyInt(), anyInt(), any());
    verify(window).updateElement(eq(GolemGui.BODY_SLOT), eq(HEADER_ROW), any(GolemElement.class));
  }

  @Test
  void healthThatKeepsTheShownValueUpdatesNothing() {
    openAndDraw();
    GolemWindow window = onlyWindow();
    health.set(19.4D);

    scheduler.advance(LiveRefresh.POLL_TICKS * 3);

    verify(window, never()).updateElement(anyInt(), anyInt(), any());
  }

  @Test
  void aModeChangeUpdatesTheModeAndWorkStatus() {
    openAndDraw();
    GolemWindow window = onlyWindow();
    mode.set(GolemMode.FOLLOW);

    scheduler.advance(LiveRefresh.POLL_TICKS);

    verify(window, times(2)).updateElement(anyInt(), anyInt(), any());
    verify(window).updateElement(eq(GolemGui.BODY_SLOT), eq(HEADER_ROW), any(GolemElement.class));
    verify(window).updateElement(eq(GolemGui.MODE_SLOT), eq(HEADER_ROW), any(GolemElement.class));
  }

  @Test
  void theMainPagePlacesTheCombatToggleNextToMode() {
    openAndDraw();

    verify(onlyWindow()).setElement(eq(GolemGui.COMBAT_SLOT), eq(HEADER_ROW), any(GolemElement.class));
  }

  @Test
  void clickingTheCombatToggleTurnsCombatOffOnTheGolemSchedulerAndUpdatesInPlace() {
    openAndDraw();
    GolemWindow window = onlyWindow();
    GolemElement toggle = placed(window, GolemGui.COMBAT_SLOT, HEADER_ROW);

    click(toggle, ClickKind.LEFT);
    scheduler.advance(0);

    assertThat(combatOff.get()).isTrue();
    verify(handle).setCombat(false);
    verify(window).updateElement(eq(GolemGui.COMBAT_SLOT), eq(HEADER_ROW), any(GolemElement.class));
    assertThat(windows.constructed()).hasSize(1);
    assertThat(scheduler.violations()).isEmpty();
  }

  @Test
  void eachStateIconHasItsOwnModelPathSoTheFirstStateShownDoesNotStick() {
    openAndDraw();
    GolemWindow window = onlyWindow();

    click(placed(window, GolemGui.COMBAT_SLOT, HEADER_ROW), ClickKind.LEFT);
    scheduler.advance(0);

    themes.verify(() -> GolemTheme.element("golem-combat", Id.minecraft("iron_sword"), "gui", "golemancy", "combat", "on"));
    themes.verify(() -> GolemTheme.element("golem-combat", Id.minecraft("barrier"), "gui", "golemancy", "combat", "off"));
    themes.verify(() -> GolemTheme.element("golem-mode", Id.minecraft("iron_pickaxe"), "gui", "golemancy", "mode", GolemMode.WORK.id()));
    themes.verify(() -> GolemTheme.element("golem-body", Id.minecraft("iron_block"), "gui", "golemancy", "body", GolemBody.IRON.id()));
  }

  @Test
  void clickingTheCombatToggleAgainTurnsCombatBackOn() {
    combatOff.set(true);
    openAndDraw();
    GolemWindow window = onlyWindow();
    GolemElement toggle = placed(window, GolemGui.COMBAT_SLOT, HEADER_ROW);

    click(toggle, ClickKind.LEFT);
    scheduler.advance(0);

    assertThat(combatOff.get()).isFalse();
    verify(handle).setCombat(true);
    assertThat(scheduler.violations()).isEmpty();
  }

  @Test
  void aCombatChangeFromElsewhereUpdatesTheToggleInPlace() {
    openAndDraw();
    GolemWindow window = onlyWindow();
    combatOff.set(true);

    scheduler.advance(LiveRefresh.POLL_TICKS);

    verify(window).updateElement(eq(GolemGui.COMBAT_SLOT), eq(HEADER_ROW), any(GolemElement.class));
    assertThat(scheduler.violations()).isEmpty();
  }

  @Test
  void aGuardiansCombatToggleIsLockedAndIgnoresClicks() {
    cores.set(List.of(GolemCoreType.GUARDIAN));
    openAndDraw();
    GolemElement toggle = placed(onlyWindow(), GolemGui.COMBAT_SLOT, HEADER_ROW);

    click(toggle, ClickKind.LEFT);
    scheduler.advance(0);

    assertThat(combatOff.get()).isFalse();
    verify(handle, never()).setCombat(anyBoolean());
  }

  @Test
  void essenceUpdatesTheEssenceElement() {
    openAndDraw();
    GolemWindow window = onlyWindow();
    essence.set(7);

    scheduler.advance(LiveRefresh.POLL_TICKS);

    verify(window, times(1)).updateElement(anyInt(), anyInt(), any());
    verify(window).updateElement(eq(GolemGui.ESSENCE_SLOT), eq(ACTION_ROW), any(GolemElement.class));
  }

  @Test
  void theStatisticsLoreUpdatesTheBodyElement() {
    openAndDraw();
    GolemWindow window = onlyWindow();
    tasks.set(5L);

    scheduler.advance(LiveRefresh.POLL_TICKS);

    verify(window, times(1)).updateElement(anyInt(), anyInt(), any());
    verify(window).updateElement(eq(GolemGui.BODY_SLOT), eq(HEADER_ROW), any(GolemElement.class));
  }

  @Test
  void aSlottedCoreUpdatesTheCoreSlotsAndTheEssenceElement() {
    openAndDraw();
    GolemWindow window = onlyWindow();
    cores.set(List.of(GolemCoreType.BREAKER, GolemCoreType.GATHERER));

    scheduler.advance(LiveRefresh.POLL_TICKS);

    verify(window, times(3)).updateElement(anyInt(), anyInt(), any());
    verify(window).updateElement(eq(GolemGui.PRIMARY_CORE_SLOT), eq(GolemGui.CORE_ROW), any(GolemElement.class));
    verify(window).updateElement(eq(GolemGui.SECOND_CORE_SLOT), eq(GolemGui.CORE_ROW), any(GolemElement.class));
    verify(window).updateElement(eq(GolemGui.ESSENCE_SLOT), eq(ACTION_ROW), any(GolemElement.class));
  }

  @Test
  void aSlottedRuneUpdatesTheRuneRow() {
    openAndDraw();
    GolemWindow window = onlyWindow();
    runes.set(List.of(new GolemRune(GolemRuneType.MIGHT, 1)));

    scheduler.advance(LiveRefresh.POLL_TICKS);

    verify(window).updateElement(eq(GolemLayout.centeredPosition(0, 2)), eq(RUNE_ROW), any(GolemElement.class));
    verify(window, never()).updateElement(anyInt(), eq(ACTION_ROW), any());
    verify(window, never()).updateElement(anyInt(), eq(HEADER_ROW), any());
  }

  @Test
  void aBoneGolemsRuneRowShowsItsOpenAndLockedSlots() {
    body.set(GolemBody.BONE);
    carried.set(List.of());
    openAndDraw();
    GolemWindow window = onlyWindow();

    verify(window, times(BONE_LAYOUT.maxSlots() + 1)).setElement(anyInt(), eq(RUNE_ROW), any(GolemElement.class));
    for (int index = 0; index < BONE_LAYOUT.maxSlots(); index++) {
      verify(window).setElement(eq(GolemLayout.centeredPosition(index, BONE_LAYOUT.maxSlots())), eq(RUNE_ROW), any(GolemElement.class));
    }
  }

  @Test
  void aRuneSlottedIntoABoneGolemUpdatesItsRuneRow() {
    body.set(GolemBody.BONE);
    carried.set(List.of());
    openAndDraw();
    GolemWindow window = onlyWindow();
    runes.set(List.of(new GolemRune(GolemRuneType.SWIFTNESS, 1)));

    scheduler.advance(LiveRefresh.POLL_TICKS);

    verify(window, times(BONE_LAYOUT.maxSlots() + 1)).updateElement(anyInt(), eq(RUNE_ROW), any(GolemElement.class));
    verify(window, times(BONE_LAYOUT.maxSlots() + 1)).updateElement(anyInt(), anyInt(), any());
    verify(window).updateElement(eq(GolemLayout.centeredPosition(0, BONE_LAYOUT.maxSlots())), eq(RUNE_ROW), any(GolemElement.class));
  }

  @Test
  void aBoneGolemShowsASixSlotEquipmentRowAndOtherBodiesDoNot() {
    body.set(GolemBody.BONE);
    carried.set(List.of());
    GolemWindow bone = openCarriedPage();

    ArgumentCaptor<GolemElement> placed = ArgumentCaptor.forClass(GolemElement.class);
    verify(bone, times(GolemEquipmentSlot.values().length)).setElement(anyInt(), eq(EQUIPMENT_ROW), placed.capture());
    assertThat(placed.getAllValues()).extracting(GolemElement::getId).containsExactly("golem-equipment-helmet", "golem-equipment-chestplate",
        "golem-equipment-leggings", "golem-equipment-boots", "golem-equipment-main_hand", "golem-equipment-off_hand");
    for (GolemEquipmentSlot slot : GolemEquipmentSlot.values()) {
      verify(bone).setElement(eq(GolemGui.equipmentPosition(slot)), eq(EQUIPMENT_ROW), any(GolemElement.class));
    }
  }

  @Test
  void armorSitsTogetherApartFromTheHands() {
    assertThat(GolemGui.equipmentPosition(GolemEquipmentSlot.BOOTS)).isEqualTo(GolemGui.equipmentPosition(GolemEquipmentSlot.LEGGINGS) + 1);
    assertThat(GolemGui.equipmentPosition(GolemEquipmentSlot.MAIN_HAND)).isEqualTo(GolemGui.equipmentPosition(GolemEquipmentSlot.BOOTS) + 2);
    assertThat(GolemGui.equipmentPosition(GolemEquipmentSlot.HELMET)).isEqualTo(-GolemGui.equipmentPosition(GolemEquipmentSlot.OFF_HAND));
  }

  @Test
  void aNonBoneGolemHasNoEquipmentRow() {
    carried.set(List.of());
    equipment.set(Map.of(GolemEquipmentSlot.HELMET, "iron_helmet-1"));
    GolemWindow page = openCarriedPage();

    verify(page, never()).setElement(anyInt(), eq(EQUIPMENT_ROW), any(GolemElement.class));
  }

  @Test
  void aWornItemUpdatesOnlyItsOwnSlot() {
    body.set(GolemBody.BONE);
    carried.set(List.of());
    GolemWindow window = openCarriedPage();
    equipment.set(Map.of(GolemEquipmentSlot.BOOTS, "iron_boots-1"));

    scheduler.advance(LiveRefresh.POLL_TICKS);

    verify(window, times(1)).updateElement(anyInt(), anyInt(), any());
    verify(window).updateElement(eq(GolemGui.equipmentPosition(GolemEquipmentSlot.BOOTS)), eq(EQUIPMENT_ROW), any(GolemElement.class));
  }

  @Test
  void clickingAWornItemTwiceHandsItBackOnlyOnce() {
    body.set(GolemBody.BONE);
    carried.set(List.of());
    equipment.set(Map.of(GolemEquipmentSlot.BOOTS, "iron_boots-1"));
    ItemRef boots = GolemTestItems.stack(Id.minecraft("iron_boots"), 1);
    when(handle.unequip(GolemEquipmentSlot.BOOTS, "iron_boots-1")).thenReturn(Optional.of(boots)).thenReturn(Optional.empty());
    GolemElement element = equipmentElement(openCarriedPage(), "golem-equipment-boots");

    click(element, ClickKind.LEFT);
    click(element, ClickKind.LEFT);
    scheduler.advance(0);

    verify(handle, times(2)).unequip(GolemEquipmentSlot.BOOTS, "iron_boots-1");
    verify(inventory, times(1)).addItem(any(ItemRef.class));
    assertThat(scheduler.violations()).isEmpty();
  }

  @Test
  void aShiftClickOnAWornItemTakesItBackOnce() {
    body.set(GolemBody.BONE);
    carried.set(List.of());
    equipment.set(Map.of(GolemEquipmentSlot.MAIN_HAND, "bow-1"));
    ItemRef bow = GolemTestItems.stack(Id.minecraft("bow"), 1);
    when(handle.unequip(GolemEquipmentSlot.MAIN_HAND, "bow-1")).thenReturn(Optional.of(bow)).thenReturn(Optional.empty());
    GolemElement element = equipmentElement(openCarriedPage(), "golem-equipment-main_hand");

    click(element, ClickKind.SHIFT_LEFT);
    click(element, ClickKind.LEFT);
    scheduler.advance(0);

    verify(inventory, times(1)).addItem(any(ItemRef.class));
  }

  @Test
  void anItemFromTheCursorIsEquippedOneAtATimeIntoAnEmptySlot() {
    body.set(GolemBody.BONE);
    carried.set(List.of());
    ItemRef cursor = GolemTestItems.stack(Id.minecraft("iron_helmet"), 2);
    when(inventory.cursor()).thenReturn(cursor);
    when(handle.equip(eq(GolemEquipmentSlot.HELMET), any(ItemRef.class))).thenReturn(true);
    GolemElement element = equipmentElement(openCarriedPage(), "golem-equipment-helmet");

    click(element, ClickKind.LEFT);
    scheduler.advance(0);

    ArgumentCaptor<ItemRef> equipped = ArgumentCaptor.forClass(ItemRef.class);
    verify(handle).equip(eq(GolemEquipmentSlot.HELMET), equipped.capture());
    assertThat(equipped.getValue().amount()).isEqualTo(1);
    assertThat(cursor.amount()).isEqualTo(1);
    verify(inventory, never()).addItem(any(ItemRef.class));
  }

  @Test
  void anItemThatDoesNotFitTheSlotStaysOnTheCursor() {
    body.set(GolemBody.BONE);
    carried.set(List.of());
    ItemRef cursor = GolemTestItems.stack(Id.minecraft("iron_boots"), 1);
    when(inventory.cursor()).thenReturn(cursor);
    GolemElement element = equipmentElement(openCarriedPage(), "golem-equipment-helmet");

    click(element, ClickKind.LEFT);
    scheduler.advance(0);

    verify(handle, never()).equip(any(GolemEquipmentSlot.class), any(ItemRef.class));
    verify(inventory, never()).setCursor(any());
    assertThat(cursor.amount()).isEqualTo(1);
    hud.verify(() -> HudStatus.show(eq(player), anyString()), times(1));
  }

  @Test
  void anEmptyCursorOnAnEmptySlotAsksForAnItem() {
    body.set(GolemBody.BONE);
    carried.set(List.of());
    when(inventory.cursor()).thenReturn(FakeItem.empty());
    GolemElement element = equipmentElement(openCarriedPage(), "golem-equipment-main_hand");

    click(element, ClickKind.LEFT);
    scheduler.advance(0);

    verify(handle, never()).equip(any(GolemEquipmentSlot.class), any(ItemRef.class));
    hud.verify(() -> HudStatus.show(eq(player), anyString()), times(1));
  }

  @Test
  void aRefusedEquipHandsTheTakenItemBackToThePlayer() {
    body.set(GolemBody.BONE);
    carried.set(List.of());
    ItemRef cursor = GolemTestItems.stack(Id.minecraft("shield"), 1);
    when(inventory.cursor()).thenReturn(cursor);
    when(handle.equip(any(GolemEquipmentSlot.class), any(ItemRef.class))).thenReturn(false);
    GolemElement element = equipmentElement(openCarriedPage(), "golem-equipment-off_hand");

    click(element, ClickKind.LEFT);
    scheduler.advance(0);

    verify(inventory, times(1)).addItem(any(ItemRef.class));
  }

  @Test
  void aTwinCorePastTheFreeOnesTakesOneMasterworkHeartFromTheInventory() {
    ItemRef heart = GolemTestItems.stack(Id.minecraft("heart_of_the_sea"), 2);
    GolemRegistry registry = twinRegistry(heart);
    try (MockedStatic<GolemancyRuntime> runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS)) {
      runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
      GolemMastery.registerTwins(TWINS);
      try {
        openAndDraw();
        click(placed(onlyWindow(), GolemGui.SECOND_CORE_SLOT, GolemGui.CORE_ROW), ClickKind.LEFT);
        scheduler.advance(0);
      } finally {
        GolemMastery.unregisterTwins(TWINS);
      }
    }

    verify(registry).addCore(handle, GolemCoreType.LUMBER, true);
    assertThat(heart.amount()).isEqualTo(1);
    verify(inventory, never()).addItem(any(ItemRef.class));
  }

  @Test
  void aHeartTheRegistryDidNotSpendGoesBackToThePlayer() {
    ItemRef heart = GolemTestItems.stack(Id.minecraft("heart_of_the_sea"), 2);
    GolemRegistry registry = twinRegistry(heart);
    when(registry.addCore(handle, GolemCoreType.LUMBER, true)).thenReturn(new GolemRegistry.CoreSlotting(Optional.empty(), false));
    try (MockedStatic<GolemancyRuntime> runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS)) {
      runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
      GolemMastery.registerTwins(TWINS);
      try {
        openAndDraw();
        click(placed(onlyWindow(), GolemGui.SECOND_CORE_SLOT, GolemGui.CORE_ROW), ClickKind.LEFT);
        scheduler.advance(0);
      } finally {
        GolemMastery.unregisterTwins(TWINS);
      }
    }

    verify(inventory, times(1)).addItem(any(ItemRef.class));
  }

  @Test
  void aTwinCorePastTheFreeOnesWithoutAHeartStaysOnTheCursor() {
    ItemRef heart = GolemTestItems.stack(Id.minecraft("heart_of_the_sea"), 1);
    GolemRegistry registry = twinRegistry(heart);
    items.when(() -> GolemItems.kindOf(heart)).thenReturn(Optional.empty());
    try (MockedStatic<GolemancyRuntime> runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS)) {
      runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
      GolemMastery.registerTwins(TWINS);
      try {
        openAndDraw();
        click(placed(onlyWindow(), GolemGui.SECOND_CORE_SLOT, GolemGui.CORE_ROW), ClickKind.LEFT);
        scheduler.advance(0);
      } finally {
        GolemMastery.unregisterTwins(TWINS);
      }
    }

    verify(registry, never()).addCore(any(GolemHandle.class), any(GolemCoreType.class), anyBoolean());
    assertThat(inventory.cursor().amount()).isEqualTo(1);
    assertThat(heart.amount()).isEqualTo(1);
  }

  private GolemRegistry twinRegistry(ItemRef heart) {
    ItemRef core = GolemTestItems.stack(Id.minecraft("paper"), 1);
    when(inventory.cursor()).thenReturn(core);
    items.when(() -> GolemItems.coreOf(core)).thenReturn(Optional.of(GolemCoreType.LUMBER));
    items.when(() -> GolemItems.kindOf(heart)).thenReturn(Optional.of(GolemItemKind.MASTERWORK_HEART));
    lenient().when(inventory.size()).thenReturn(9);
    lenient().when(inventory.item(anyInt())).thenAnswer(invocation -> invocation.<Integer>getArgument(0) == 4 ? heart : FakeItem.empty());
    GolemRegistry registry = mock(GolemRegistry.class);
    lenient().when(registry.twinOpen(handle)).thenReturn(true);
    lenient().when(registry.twins(OWNER)).thenReturn(2);
    lenient().when(registry.addCore(handle, GolemCoreType.LUMBER, true)).thenReturn(new GolemRegistry.CoreSlotting(Optional.empty(), true));
    return registry;
  }

  @Test
  void aStateThatNeverChangesUpdatesNothingForever() {
    openAndDraw();
    GolemWindow window = onlyWindow();

    scheduler.advance(LiveRefresh.POLL_TICKS * 50);

    verify(window, never()).updateElement(anyInt(), anyInt(), any());
    assertThat(windows.constructed()).hasSize(1);
    assertThat(scheduler.pending()).isEqualTo(1);
  }

  @Test
  void aMutationFromTheWindowUpdatesInPlaceToo() {
    openAndDraw();
    GolemWindow window = onlyWindow();
    mode.set(GolemMode.STAY);
    scheduler.advance(LiveRefresh.POLL_TICKS);
    ArgumentCaptor<GolemElement> element = ArgumentCaptor.forClass(GolemElement.class);
    verify(window).updateElement(eq(GolemGui.MODE_SLOT), eq(HEADER_ROW), element.capture());

    click(element.getValue(), ClickKind.LEFT);
    scheduler.advance(0);

    assertThat(mode.get()).isNotEqualTo(GolemMode.STAY);
    verify(window, times(2)).updateElement(eq(GolemGui.MODE_SLOT), eq(HEADER_ROW), any(GolemElement.class));
    assertThat(windows.constructed()).hasSize(1);
    assertThat(scheduler.violations()).isEmpty();
  }

  @Test
  void closingTheWindowStopsTheRefreshAndLeavesNothingScheduled() {
    openAndDraw();
    GolemWindow window = onlyWindow();
    scheduler.advance(LiveRefresh.POLL_TICKS * 2);
    closeCallbacks.getFirst().accept(window);
    int reads = stateReads.get();
    carried.set(List.of("cobblestone-99"));

    scheduler.advance(LiveRefresh.POLL_TICKS * 20);

    assertThat(stateReads.get()).isEqualTo(reads);
    verify(window, never()).updateElement(anyInt(), anyInt(), any());
    assertThat(scheduler.pending()).isZero();
  }

  @Test
  void aWindowReplacedByAnotherMenuStopsTheRefresh() {
    openAndDraw();
    GolemWindow window = onlyWindow();
    visibility.get(window).set(false);
    carried.set(List.of("cobblestone-99"));

    scheduler.advance(LiveRefresh.POLL_TICKS * 20);

    verify(window, never()).updateElement(anyInt(), anyInt(), any());
    verify(window, never()).close();
    assertThat(scheduler.pending()).isZero();
    hud.verify(() -> HudStatus.show(any(PlayerRef.class), anyString()), never());
  }

  @Test
  void aPlayerWhoQuitsStopsTheRefresh() {
    openAndDraw();
    GolemWindow window = onlyWindow();
    online.set(false);
    carried.set(List.of("cobblestone-99"));

    scheduler.advance(LiveRefresh.POLL_TICKS * 20);

    verify(window, never()).updateElement(anyInt(), anyInt(), any());
    assertThat(scheduler.pending()).isZero();
  }

  @Test
  void aGolemThatIsReleasedOrPackedClosesTheGui() {
    openAndDraw();
    GolemWindow window = onlyWindow();
    retired.set(true);

    scheduler.advance(LiveRefresh.POLL_TICKS);

    verify(window, times(1)).close();
    hud.verify(() -> HudStatus.show(eq(player), anyString()), times(1));
    assertThat(scheduler.pending()).isZero();
    assertThat(scheduler.violations()).isEmpty();
  }

  @Test
  void aGolemThatDiesOrUnloadsClosesTheGui() {
    openAndDraw();
    GolemWindow window = onlyWindow();
    valid.set(false);

    scheduler.advance(LiveRefresh.POLL_TICKS);

    verify(window, times(1)).close();
    assertThat(scheduler.pending()).isZero();
  }

  @Test
  void aGolemSchedulerThatRetiresTheReadClosesTheGui() {
    openAndDraw();
    GolemWindow window = onlyWindow();

    scheduler.retire(golem);
    scheduler.advance(LiveRefresh.POLL_TICKS);

    verify(window, times(1)).close();
    assertThat(scheduler.pending()).isZero();
  }

  @Test
  void nothingIsScheduledWhileNoGolemGuiIsOpen() {
    scheduler.advance(LiveRefresh.POLL_TICKS * 100);

    assertThat(scheduler.pending()).isZero();
    assertThat(stateReads).hasValue(0);
    assertThat(windows.constructed()).isEmpty();
  }

  @Test
  void openingAGolemThatIsAlreadyGoneStartsNoRefresh() {
    retired.set(true);

    GolemGui.open(player, handle, gestures);
    scheduler.advance(LiveRefresh.POLL_TICKS * 100);

    assertThat(windows.constructed()).isEmpty();
    assertThat(scheduler.pending()).isZero();
  }

  @Test
  void theMainPageIsAGridThatNamesEachTileForNativeClients() {
    openAndDraw();

    PanelView view = MenuReplay.view(onlyWindow());

    assertThat(view.layout()).isEqualTo(PanelLayout.GRID);
    PanelTile body = MenuReplay.tile(view, GolemGui.BODY_SLOT, HEADER_ROW);
    assertThat(body.role()).isEqualTo(TileRole.INFO);
    assertThat(body.value()).isEqualTo("20/20");
    PanelTile mode = MenuReplay.tile(view, GolemGui.MODE_SLOT, HEADER_ROW);
    String work = GolemMode.WORK.displayName().resolve();
    assertThat(mode.role()).isEqualTo(TileRole.SETTING);
    assertThat(mode.hint().kind()).isEqualTo(HintKind.CHOICE);
    assertThat(mode.hint().typed()).isFalse();
    assertThat(mode.hint().options()).contains(work);
    assertThat(mode.value()).isEqualTo(work);
    assertThat(MenuReplay.actions(mode)).containsEntry(ClickKind.LEFT, Text.key("adapt.gui.common.next").resolve())
        .containsEntry(ClickKind.RIGHT, Text.key("adapt.gui.common.previous").resolve());
    assertThat(mode.lore()).hasSize(3);
    assertThat(mode.description()).containsExactly(mode.lore().getFirst());
    PanelTile release = MenuReplay.tile(view, GolemGui.RELEASE_SLOT, ACTION_ROW);
    assertThat(release.role()).isEqualTo(TileRole.ACTION);
    assertThat(release.hint().kind()).isEqualTo(HintKind.DESTRUCTIVE);
    assertThat(MenuReplay.actions(release)).containsEntry(ClickKind.LEFT, Text.key("adapt.golemancy.gui.release").resolve());
    assertThat(MenuReplay.tile(view, GolemGui.PRIMARY_CORE_SLOT, GolemGui.CORE_ROW).role()).isEqualTo(TileRole.INFO);
    assertThat(MenuReplay.tile(view, GolemGui.CHANNEL_SLOT, HEADER_ROW).role()).isEqualTo(TileRole.NAVIGATION);
    assertThat(MenuReplay.tile(view, GolemGui.CARRIED_TAB_SLOT, ACTION_ROW).role()).isEqualTo(TileRole.NAVIGATION);
  }

  @Test
  void theCarriedPageNamesItsTilesForNativeClients() {
    PanelView view = MenuReplay.view(openCarriedPage());

    PanelTile carried = MenuReplay.tile(view, CARRIED_FIRST, CARRIED_ROW);
    String take = Text.key("adapt.golemancy.gui.take").resolve();
    assertThat(carried.role()).isEqualTo(TileRole.ACTION);
    assertThat(carried.lore()).last().asString().contains(take);
    assertThat(carried.description()).noneMatch(line -> line.contains(take));
    assertThat(MenuReplay.actions(carried)).containsOnlyKeys(ClickKind.LEFT, ClickKind.SHIFT_LEFT).containsValue(take);
    assertThat(MenuReplay.tile(view, GolemGui.LEFT_EDGE, GolemGui.CARRIED_ROWS - 1)).isNotNull();
  }

  @Test
  void theMainPageBuildsWithTheGolemSkin() {
    openAndDraw();

    verify(onlyWindow()).setSkin(GolemGui.SKIN);
    assertThat(GolemGui.SKIN).isEqualTo("golemancy:golem");
  }

  @Test
  void theCarriedTabOpensAWindowWithTheCarriedSkin() {
    GolemWindow carriedPage = openCarriedPage();

    verify(carriedPage).setSkin("golemancy:golem/carried");
    verify(carriedPage).setViewportHeight(GolemGui.CARRIED_ROWS);
  }

  @Test
  void annotationsLeaveTheChestTilesAsTheyWere() {
    GolemElement carried = placed(openCarriedPage(), CARRIED_FIRST, CARRIED_ROW);
    GolemElement mode = placed(onlyWindow(), GolemGui.MODE_SLOT, HEADER_ROW);

    MenuIcon modeIcon = mode.button().icon();
    MenuIcon carriedIcon = carried.button().icon();

    assertThat(modeIcon.name()).contains(GolemMode.WORK.displayName().resolve());
    assertThat(modeIcon.lore()).containsExactly("§7Do your core's jobs around home", "§7Left-click for next, right-click for", "§7previous");
    assertThat(mode.button().clickable()).isTrue();
    assertThat(carriedIcon.lore()).last().asString().contains(Text.key("adapt.golemancy.gui.take").resolve());
    assertThat(carriedIcon.amount()).isEqualTo(12);
    assertThat(placed(onlyWindow(), GolemGui.BODY_SLOT, HEADER_ROW).button().clickable()).isFalse();
  }

  @Test
  void theChannelPageIsAFormOfChannelToggles() {
    openAndDraw();
    click(placed(onlyWindow(), GolemGui.CHANNEL_SLOT, HEADER_ROW), ClickKind.LEFT);
    scheduler.advance(0);
    GolemWindow channels = windows.constructed().getLast();

    PanelView view = MenuReplay.view(channels);

    assertThat(windows.constructed()).hasSize(2);
    assertThat(view.layout()).isEqualTo(PanelLayout.FORM);
    assertThat(view.breadcrumb()).hasSize(1);
    assertThat(MenuReplay.tile(view, GolemGui.LEFT_EDGE, GolemGui.CHANNEL_FOOTER_ROW)).isNotNull();
    assertThat(MenuReplay.tile(view, GolemGui.RIGHT_EDGE, GolemGui.CHANNEL_FOOTER_ROW)).isNotNull();
    PanelTile first = view.tiles().stream().filter(tile -> tile.hint() != null && tile.hint().kind() == HintKind.TOGGLE).findFirst().orElseThrow();
    assertThat(first.role()).isEqualTo(TileRole.SETTING);
    assertThat(first.hint().value()).isEqualTo("OFF");
    assertThat(first.description()).isEmpty();
    assertThat(view.tiles().stream().filter(tile -> tile.hint() != null && tile.hint().kind() == HintKind.TOGGLE)).hasSize(16);
  }

  @ParameterizedTest
  @EnumSource(ClickKind.class)
  void onlyALeftClickSlotsTheCursorRuneIntoAnEmptySocket(ClickKind kind) {
    ItemRef cursor = GolemTestItems.stack(Id.minecraft("amethyst_shard"), 3);
    GolemRune rune = new GolemRune(GolemRuneType.MIGHT, 1);
    when(inventory.cursor()).thenReturn(cursor);
    items.when(() -> GolemItems.runeOf(cursor)).thenReturn(Optional.of(rune));
    stubRuneWrites();
    try (MockedStatic<GolemStats> stats = mockStatic(GolemStats.class)) {
      openAndDraw();
      click(placed(onlyWindow(), GolemLayout.centeredPosition(0, 2), RUNE_ROW), kind);
      scheduler.advance(0);
    }

    assertThat(runes.get()).isEqualTo(kind == ClickKind.LEFT ? List.of(rune) : List.of());
    assertThat(cursor.amount()).isEqualTo(kind == ClickKind.LEFT ? 2 : 3);
  }

  @ParameterizedTest
  @EnumSource(ClickKind.class)
  void aLeftOrShiftClickTakesAFilledRuneSocketBackAndOnlyOnce(ClickKind kind) {
    GolemRune rune = new GolemRune(GolemRuneType.MIGHT, 1);
    runes.set(List.of(rune));
    stubRuneWrites();
    try (MockedStatic<GolemStats> stats = mockStatic(GolemStats.class)) {
      openAndDraw();
      GolemElement socket = placed(onlyWindow(), GolemLayout.centeredPosition(0, 2), RUNE_ROW);
      click(socket, kind);
      scheduler.advance(0);
      click(socket, kind);
      scheduler.advance(0);
    }

    boolean takes = kind == ClickKind.LEFT || kind.isShift();
    assertThat(runes.get()).isEqualTo(takes ? List.of() : List.of(rune));
    verify(inventory, times(takes ? 1 : 0)).addItem(any(ItemRef.class));
  }

  @Test
  void aShiftClickedInventoryRuneMovesOneFromThatStackIntoAFreeSocket() {
    ItemRef stack = GolemTestItems.stack(Id.minecraft("amethyst_shard"), 3);
    GolemRune rune = new GolemRune(GolemRuneType.MIGHT, 1);
    when(inventory.item(12)).thenReturn(stack);
    items.when(() -> GolemItems.runeOf(stack)).thenReturn(Optional.of(rune));
    stubRuneWrites();
    try (MockedStatic<GolemStats> stats = mockStatic(GolemStats.class)) {
      openAndDraw();
      inventoryShift(onlyWindow()).shifted(null, 12);
      scheduler.advance(0);
    }

    assertThat(runes.get()).containsExactly(rune);
    assertThat(stack.amount()).isEqualTo(2);
    verify(inventory).setItem(12, stack);
    verify(inventory, never()).addItem(any(ItemRef.class));
    verify(inventory, never()).setCursor(any());
  }

  @Test
  void theLastRuneOfAShiftClickedStackEmptiesItsInventorySlot() {
    ItemRef stack = GolemTestItems.stack(Id.minecraft("amethyst_shard"), 1);
    GolemRune rune = new GolemRune(GolemRuneType.TIDE, 2);
    when(inventory.item(3)).thenReturn(stack);
    items.when(() -> GolemItems.runeOf(stack)).thenReturn(Optional.of(rune));
    stubRuneWrites();
    try (MockedStatic<GolemStats> stats = mockStatic(GolemStats.class)) {
      openAndDraw();
      inventoryShift(onlyWindow()).shifted(null, 3);
      scheduler.advance(0);
    }

    ArgumentCaptor<ItemRef> left = ArgumentCaptor.forClass(ItemRef.class);
    verify(inventory).setItem(eq(3), left.capture());
    assertThat(left.getValue().isEmpty()).isTrue();
    assertThat(runes.get()).containsExactly(rune);
  }

  @Test
  void aShiftClickedItemThatIsNotARuneStaysWhereItIs() {
    ItemRef stack = GolemTestItems.stack(Id.minecraft("cobblestone"), 5);
    when(inventory.item(20)).thenReturn(stack);
    items.when(() -> GolemItems.runeOf(stack)).thenReturn(Optional.empty());
    stubRuneWrites();
    openAndDraw();

    inventoryShift(onlyWindow()).shifted(null, 20);
    scheduler.advance(0);

    assertThat(stack.amount()).isEqualTo(5);
    assertThat(runes.get()).isEmpty();
    verify(inventory, never()).setItem(anyInt(), any());
    verify(inventory, never()).addItem(any(ItemRef.class));
  }

  @Test
  void aShiftClickedRuneWithNoFreeSocketIsHandedBackWithNothingLostOrGained() {
    GolemRune slotted = new GolemRune(GolemRuneType.SWIFTNESS, 1);
    runes.set(List.of(slotted, slotted));
    ItemRef stack = GolemTestItems.stack(Id.minecraft("amethyst_shard"), 4);
    GolemRune rune = new GolemRune(GolemRuneType.MIGHT, 1);
    when(inventory.item(9)).thenReturn(stack);
    items.when(() -> GolemItems.runeOf(stack)).thenReturn(Optional.of(rune));
    stubRuneWrites();
    try (MockedStatic<GolemStats> stats = mockStatic(GolemStats.class)) {
      openAndDraw();
      inventoryShift(onlyWindow()).shifted(null, 9);
      scheduler.advance(0);
    }

    ArgumentCaptor<ItemRef> returned = ArgumentCaptor.forClass(ItemRef.class);
    verify(inventory).addItem(returned.capture());
    assertThat(stack.amount() + returned.getValue().amount()).isEqualTo(4);
    assertThat(runes.get()).containsExactly(slotted, slotted);
    verify(handle, never()).setRunes(any());
    hud.verify(() -> HudStatus.show(eq(player), anyString()), times(1));
  }

  @Test
  void aShiftClickedRuneTheBodyCannotUseIsHandedBack() {
    body.set(GolemBody.FROST);
    runeEffects.when(() -> GolemRunes.layout(eq(GolemBody.FROST), any(UUID.class), anyBoolean()))
        .thenReturn(new GolemRuneLayout(2, List.of(1, 2), 3, List.of(1, 2, 3), Set.of(GolemRuneType.EMBER)));
    ItemRef stack = GolemTestItems.stack(Id.minecraft("amethyst_shard"), 2);
    when(inventory.item(30)).thenReturn(stack);
    items.when(() -> GolemItems.runeOf(stack)).thenReturn(Optional.of(new GolemRune(GolemRuneType.EMBER, 1)));
    stubRuneWrites();
    try (MockedStatic<GolemStats> stats = mockStatic(GolemStats.class)) {
      openAndDraw();
      inventoryShift(onlyWindow()).shifted(null, 30);
      scheduler.advance(0);
    }

    ArgumentCaptor<ItemRef> returned = ArgumentCaptor.forClass(ItemRef.class);
    verify(inventory).addItem(returned.capture());
    assertThat(stack.amount() + returned.getValue().amount()).isEqualTo(2);
    assertThat(runes.get()).isEmpty();
    hud.verify(() -> HudStatus.show(eq(player), anyString()), times(1));
  }

  @Test
  void onlyTheMainPageTakesRunesByShiftClick() {
    GolemWindow carriedPage = openCarriedPage();

    verify(carriedPage, never()).onInventoryShift(any());
    assertThat(inventoryShift(onlyWindow())).isNotNull();
  }

  @ParameterizedTest
  @EnumSource(ClickKind.class)
  void onlyLeftAndShiftLeftTakeACarriedTileAndOnlyOnce(ClickKind kind) {
    stubCarriedRemoval();
    GolemElement tile = placed(openCarriedPage(), CARRIED_FIRST, CARRIED_ROW);

    click(tile, kind);
    scheduler.advance(0);
    click(tile, kind);
    scheduler.advance(0);

    boolean takes = kind == ClickKind.LEFT || kind == ClickKind.SHIFT_LEFT;
    verify(inventory, times(takes ? 1 : 0)).addItem(any(ItemRef.class));
    verify(handle, times(takes ? 2 : 0)).removeCarried("cobblestone-12");
    assertThat(carried.get()).isEqualTo(takes ? List.of("oak_log-4") : List.of("cobblestone-12", "oak_log-4"));
  }

  @ParameterizedTest
  @EnumSource(ClickKind.class)
  void noClickDoesAnythingOnALockedRuneSocketOrTheBody(ClickKind kind) {
    body.set(GolemBody.BONE);
    stubRuneWrites();
    openAndDraw();
    GolemWindow window = onlyWindow();
    int lockedIndex = BONE_LAYOUT.unlockedSlots();
    GolemElement locked = placed(window, GolemLayout.centeredPosition(lockedIndex, BONE_LAYOUT.maxSlots()), RUNE_ROW);
    GolemElement golemBody = placed(window, GolemGui.BODY_SLOT, HEADER_ROW);

    click(locked, kind);
    click(golemBody, kind);
    scheduler.advance(0);

    assertThat(locked.button().clickable()).isFalse();
    assertThat(golemBody.button().clickable()).isFalse();
    verify(handle, never()).setRunes(any());
    verify(inventory, never()).addItem(any(ItemRef.class));
    assertThat(windows.constructed()).hasSize(1);
  }

  @ParameterizedTest
  @EnumSource(ClickKind.class)
  void onlyALeftClickOnTheReleaseButtonOpensTheConfirm(ClickKind kind) {
    try (MockedStatic<GolemConfirm> confirm = mockStatic(GolemConfirm.class)) {
      openAndDraw();
      click(placed(onlyWindow(), GolemGui.RELEASE_SLOT, ACTION_ROW), kind);
      scheduler.advance(0);

      confirm.verify(() -> GolemConfirm.open(any(), anyString(), anyString(), any(), any()), times(kind == ClickKind.LEFT ? 1 : 0));
    }
  }

  @Test
  void twoViewersTakingTheSameCarriedStackGetItOnce() {
    stubCarriedRemoval();
    GolemGui.open(player, handle, gestures);
    GolemGui.open(player, handle, gestures);
    scheduler.advance(0);
    assertThat(windows.constructed()).hasSize(2);
    click(placed(windows.constructed().get(0), GolemGui.CARRIED_TAB_SLOT, ACTION_ROW), ClickKind.LEFT);
    scheduler.advance(0);
    click(placed(windows.constructed().get(1), GolemGui.CARRIED_TAB_SLOT, ACTION_ROW), ClickKind.LEFT);
    scheduler.advance(0);
    assertThat(windows.constructed()).hasSize(4);

    click(placed(windows.constructed().get(2), CARRIED_FIRST, CARRIED_ROW), ClickKind.LEFT);
    click(placed(windows.constructed().get(3), CARRIED_FIRST, CARRIED_ROW), ClickKind.LEFT);
    scheduler.advance(0);

    verify(inventory, times(1)).addItem(any(ItemRef.class));
    assertThat(carried.get()).containsExactly("oak_log-4");
  }

  private void stubRuneWrites() {
    lenient().when(handle.body()).thenAnswer(invocation -> body.get());
    lenient().doAnswer(invocation -> {
      runes.set(invocation.getArgument(0));
      return null;
    }).when(handle).setRunes(any());
  }

  private void stubCarriedRemoval() {
    lenient().when(handle.removeCarried(anyString())).thenAnswer(invocation -> {
      List<String> next = new ArrayList<>(carried.get());
      boolean removed = next.remove(invocation.<String>getArgument(0));
      carried.set(List.copyOf(next));
      return removed;
    });
  }

  private void click(GolemElement element, ClickKind kind) {
    MenuButton button = element.button();
    if (button.clickable()) {
      button.action().click(new MenuClick(player, null, 0, kind));
    }
  }

  private GolemWindow openCarriedPage() {
    openAndDraw();
    click(placed(onlyWindow(), GolemGui.CARRIED_TAB_SLOT, ACTION_ROW), ClickKind.LEFT);
    scheduler.advance(0);
    assertThat(windows.constructed()).hasSize(2);
    return windows.constructed().getLast();
  }

  private void openAndDraw() {
    GolemGui.open(player, handle, gestures);
    scheduler.advance(0);
    assertThat(windows.constructed()).hasSize(1);
    assertThat(scheduler.pending()).as("one pending poll after the first draw").isEqualTo(1);
  }

  private static GolemElement placed(GolemWindow window, int position, int row) {
    ArgumentCaptor<GolemElement> element = ArgumentCaptor.forClass(GolemElement.class);
    verify(window, atLeastOnce()).setElement(eq(position), eq(row), element.capture());
    return element.getValue();
  }

  private GolemElement equipmentElement(GolemWindow page, String id) {
    ArgumentCaptor<GolemElement> placed = ArgumentCaptor.forClass(GolemElement.class);
    verify(page, times(GolemEquipmentSlot.values().length)).setElement(anyInt(), eq(EQUIPMENT_ROW), placed.capture());
    return placed.getAllValues().stream().filter(element -> id.equals(element.getId())).findFirst().orElseThrow();
  }

  private static InventoryShift inventoryShift(GolemWindow window) {
    ArgumentCaptor<InventoryShift> shift = ArgumentCaptor.forClass(InventoryShift.class);
    verify(window, atLeastOnce()).onInventoryShift(shift.capture());
    return shift.getValue();
  }

  private GolemWindow onlyWindow() {
    return windows.constructed().getFirst();
  }

  private static ItemRef stack(String encoded) {
    int split = encoded.lastIndexOf('-');
    return GolemTestItems.stack(Id.minecraft(encoded.substring(0, split).toLowerCase(Locale.ROOT)), Integer.parseInt(encoded.substring(split + 1)));
  }
}

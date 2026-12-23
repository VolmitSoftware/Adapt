package art.arcane.adapt.pack.screen;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.client.theme.SkillInk;
import art.arcane.adapt.client.view.CatalogIndex;
import art.arcane.adapt.client.view.MasterworkState;
import art.arcane.adapt.client.view.SkillView;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.gui.MasterworkGui;
import art.arcane.adapt.engine.world.AdaptDebugMode;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.pack.DeliveredResources;
import art.arcane.adapt.pack.FakeMenuHost;
import art.arcane.adapt.pack.FakePackWindows;
import art.arcane.adapt.pack.PackResources;
import art.arcane.adapt.pack.TestCatalogs;
import art.arcane.adapt.pack.bake.PackBake;
import art.arcane.adapt.pack.layout.Card;
import art.arcane.adapt.pack.layout.PackArt;
import art.arcane.adapt.pack.layout.ScreenLayout;
import art.arcane.adapt.pack.manifest.PackManifest;
import art.arcane.adapt.pack.menu.PackMenuHost;
import art.arcane.adapt.pack.runtime.PackBuilds;
import art.arcane.adapt.pack.surface.PackSlot;
import art.arcane.adapt.pack.surface.TitleRun;
import art.arcane.adapt.pack.text.LegacyText;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Masterwork on the pack's skill pages through the real server: the button, its two clicks, the refusals and the masterwork mark. */
class MasterworkPackTest {
  private static final String PICKAXE = Id.adapt("pickaxe").toString();

  @TempDir
  Path data;

  @TempDir
  Path cache;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private PackBuilds builds;
  private FakePackWindows windows;
  private ServerPackBackend backend;
  private PackScreens screens;
  private DeliveredResources delivered;
  private final ScreenFixtures.Clock clock = new ScreenFixtures.Clock();

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Viewer", 0.5D, 61D, 0.5D);
    player.setOp(false);
    adapt = TestAdapt.start(platform, List.of(SkillPickaxes.class));
    adapt.core().assetInstaller().install(TestCatalogs.builtinBundle(Set.of("pickaxe")), Id.ADAPT);
    profile = adapt.join(player);
    builds = new PackBuilds(adapt.core().assets(), "3.0.0", cache, null, null, Runnable::run, 4, PackBake::build);
    builds.start();
    windows = new FakePackWindows();
    backend = new ServerPackBackend();
    delivered = new DeliveredResources(() -> builds.manifests().current());
    PackMenuHost host = new PackMenuHost(new FakeMenuHost(), windows, (PlayerRef viewer) -> true, delivered);
    screens = new PackScreens(host, backend, backend, new ScreenFixtures.Prompts(), clock, new ScreenFixtures.Speaker());
  }

  @AfterEach
  void stop() {
    builds.stop();
    adapt.close();
  }

  private void reachMasterworkLevel() {
    PlayerSkillLine line = profile.getData().getSkillLine("pickaxe");
    line.setXp(XP.getXpForLevel(AdaptConfig.get().getMutations().getRequiredSkillLevel()) + 1D);
    line.settleWithoutRewards();
  }

  private PackResources resources() {
    return delivered.get();
  }

  private ScreenLayout layout(String screen) {
    return resources().layout().screen(screen, windows.support.lowerSlots());
  }

  private MenuButton button(String role) {
    return windows.window(player).button(layout(PackSkillScreen.SCREEN).slot(role));
  }

  private boolean click(String role) {
    return windows.window(player).click(layout(PackSkillScreen.SCREEN).slot(role), ClickKind.LEFT);
  }

  /** The Masterwork button of the confirmation page. */
  private PackSlot confirm() {
    List<PackSlot> rows = layout(PackGuideScreen.SCREEN).slots(PackGuideScreen.ROWS);
    return PackGuideScreen.column(rows.getLast(), PackMasterworkScreen.BUTTON_FROM);
  }

  private MasterworkState state() {
    return CatalogIndex.line(backend.player(player), PICKAXE).masterwork();
  }

  /** Whether the open window's title draws paint {@code key}, in {@code colour} when that is not negative. */
  private boolean drawn(String key, int colour) {
    PackManifest.PaintArt art = resources().manifest().paint(key);
    assertNotNull(art, key + " is baked");
    for (TitleRun run : windows.window(player).surface.title()) {
      if (run.font().equals(art.font()) && run.text().contains(art.text()) && (colour < 0 || run.colour() == colour)) {
        return true;
      }
    }
    return false;
  }

  @Test
  void confirmingOnItsPageMasterworksTheSkillOnceThroughTheServer() {
    player.grant(MasterworkGui.PERMISSION);
    reachMasterworkLevel();
    assertEquals(MasterworkState.AVAILABLE, state());
    assertTrue(screens.openSkill(player, PICKAXE));
    assertEquals("Masterwork", LegacyText.plain(button(PackSkillScreen.MUTATE).icon().name()));

    assertTrue(click(PackSkillScreen.MUTATE));
    assertTrue(profile.getData().getMasterworks().isEmpty(), "the first click only opens the confirmation");
    assertEquals("Masterwork", LegacyText.plain(windows.window(player).button(confirm()).icon().name()));

    assertTrue(windows.window(player).click(confirm(), ClickKind.LEFT));
    assertEquals(Set.of(Id.adapt("pickaxe")), Set.copyOf(profile.getData().getMasterworks()));
    assertEquals(MasterworkState.MASTERWORKED, state());
    assertNull(windows.window(player), "the menu closes for the ceremony");
    assertTrue(screens.openSkill(player, PICKAXE));
    assertTrue(LegacyText.plain(button("icon").icon().name()).endsWith("⚜"), "the masterwork title carries the emblem");
    assertTrue(click(PackSkillScreen.MUTATE), "the done mark opens what the masterwork gave");
    assertEquals(1, profile.getData().getMasterworks().size());
    assertFalse(windows.window(player).button(confirm()).clickable(), "nothing undoes it outside debug mode");
  }

  @Test
  void inDebugModeItsPageUndoesTheMasterworkThroughTheServerOnTheSecondClick() {
    player.grant(MasterworkGui.PERMISSION);
    reachMasterworkLevel();
    assertTrue(screens.openMasterwork(player, PICKAXE));
    assertTrue(windows.window(player).click(confirm(), ClickKind.LEFT));
    assertEquals(MasterworkState.MASTERWORKED, state());
    AdaptDebugMode.setActive(player.uuid(), true);
    try {
      assertTrue(screens.openMasterwork(player, PICKAXE));
      assertEquals("Undo masterwork", LegacyText.plain(windows.window(player).button(confirm()).icon().name()));

      assertTrue(windows.window(player).click(confirm(), ClickKind.LEFT));
      assertEquals(1, profile.getData().getMasterworks().size(), "the first click only arms the undo");
      assertTrue(windows.window(player).click(confirm(), ClickKind.LEFT));
    } finally {
      AdaptDebugMode.setActive(player.uuid(), false);
    }

    assertTrue(profile.getData().getMasterworks().isEmpty());
    assertEquals(MasterworkState.AVAILABLE, state());
    assertEquals("Masterwork", LegacyText.plain(windows.window(player).button(confirm()).icon().name()));
  }

  @Test
  void withoutThePermissionThePageOffersNoMasterworkAndTheServerRefusesIt() {
    reachMasterworkLevel();
    assertEquals(MasterworkState.HIDDEN, state());
    assertTrue(screens.openSkill(player, PICKAXE));

    assertNull(button(PackSkillScreen.MUTATE));
    assertNull(backend.masterwork(player, PICKAXE));
    assertTrue(profile.getData().getMasterworks().isEmpty());
  }

  @Test
  void aPermissionLostBetweenTheClicksIsRefused() {
    player.grant(MasterworkGui.PERMISSION);
    reachMasterworkLevel();
    assertTrue(screens.openSkill(player, PICKAXE));
    assertTrue(click(PackSkillScreen.MUTATE));

    player.deny(MasterworkGui.PERMISSION);
    assertTrue(windows.window(player).click(confirm(), ClickKind.LEFT));

    assertTrue(profile.getData().getMasterworks().isEmpty());
    assertTrue(player.actionBars().stream().anyMatch((String line) -> LegacyText.plain(line).contains("not available")));
  }

  @Test
  void belowTheLevelTheButtonIsBlockedByTheLevel() {
    player.grant(MasterworkGui.PERMISSION);
    assertTrue(screens.openSkill(player, PICKAXE));

    int required = AdaptConfig.get().getMutations().getRequiredSkillLevel();
    assertEquals(List.of("Level " + required, "Masterwork or mutate, never both. Permanent."), button(PackSkillScreen.MUTATE).icon().lore().stream().map(LegacyText::plain).toList());
    click(PackSkillScreen.MUTATE);
    assertTrue(profile.getData().getMasterworks().isEmpty());
  }

  @Test
  void aMasterworkedSkillsPageAndTileCarryTheFrameInItsInkAndTheGoldEmblem() {
    player.grant(MasterworkGui.PERMISSION);
    reachMasterworkLevel();
    assertNotNull(backend.masterwork(player, PICKAXE));
    SkillView pickaxe = backend.catalog(player).skill(PICKAXE);
    int ink = SkillInk.of(pickaxe.color());

    assertTrue(screens.openSkill(player, PICKAXE));
    int iconRow = resources().layout().grid().y(layout(PackSkillScreen.SCREEN).slot("icon"));
    assertTrue(drawn(PackArt.trim(iconRow), ink), "the page header's frame");
    assertTrue(drawn(PackArt.emblem(iconRow), PackArt.MASTERWORK_GOLD), "the page header's emblem");

    assertTrue(screens.openSkills(player));
    Card card = layout(PackSkillsScreen.SCREEN).cards().get(0);
    PackSlot tile = card.icon();
    int tileRow = resources().layout().grid().y(tile);
    assertTrue(drawn(PackArt.trim(tileRow), ink), "the tile's frame");
    assertTrue(drawn(PackArt.emblem(tileRow), PackArt.MASTERWORK_GOLD), "the tile's emblem");
  }

  @Test
  void anUnmasterworkedTileHasNoMark() {
    assertTrue(screens.openSkills(player));
    int tileRow = resources().layout().grid().y(layout(PackSkillsScreen.SCREEN).cards().get(0).icon());
    assertFalse(drawn(PackArt.emblem(tileRow), -1));
  }
}

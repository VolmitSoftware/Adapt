package art.arcane.adapt.pack.screen;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.protocol.TileRole;
import art.arcane.adapt.client.view.GuideView;
import art.arcane.adapt.client.view.IconRef;
import art.arcane.adapt.client.view.RecipeView;
import art.arcane.adapt.pack.FakeMenuHost;
import art.arcane.adapt.pack.FakePackWindows;
import art.arcane.adapt.pack.PackResources;
import art.arcane.adapt.pack.PackSamples;
import art.arcane.adapt.pack.layout.ScreenLayout;
import art.arcane.adapt.pack.menu.PackMenuHost;
import art.arcane.adapt.pack.surface.PackSlot;
import art.arcane.adapt.pack.surface.PackSupport;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuIcon;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.util.common.misc.MenuSounds;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class PackGuideScreenTest {
  private static final String AGILITY = "adapt:agility";
  private static final String JUMP = "adapt:agility/super_jump";
  private static final RecipeView.Item FEATHER = new RecipeView.Item(IconRef.item("minecraft:feather"), "", "", 2, List.of());
  private static final RecipeView.Item BOOTS = new RecipeView.Item(new IconRef("minecraft:leather_boots", 7, null, null), "Springs", "", 1, List.of());

  private final FakePlayer player = new FakePlayer("Viewer", new Loc(new FakeWorld("world"), 0, 64, 0));
  private final FakePackWindows windows = new FakePackWindows();
  private final PackResources resources = PackSamples.resources();
  private final Set<PlayerRef> book = new HashSet<>(Set.of(player));
  private final PackMenuHost host = new PackMenuHost(new FakeMenuHost(), windows, book::contains, () -> resources);
  private final ScreenFixtures.Server server = new ScreenFixtures.Server();
  private final ScreenFixtures.Speaker speaker = new ScreenFixtures.Speaker();
  private final PackScreens screens = new PackScreens(host, server, server, new ScreenFixtures.Prompts(), new ScreenFixtures.Clock(), speaker);

  PackGuideScreenTest() {
    server.screens = screens;
    server.guides = Map.of(AGILITY, guide());
  }

  @AfterEach
  void uninstall() {
    AdaptPorts.uninstall(PackScreens.class);
  }

  /**
   * Agility's guide for a player with Super Jump I: an open how-to page, an item page open at Super Jump I, one locked
   * at II and one hidden at III.
   */
  private static GuideView guide() {
    return new GuideView(AGILITY, List.of(
        new GuideView.Entry("leap", "How to", FEATHER, "Leap far", "", 0, "", List.of(
            new GuideView.Line("Sprint, then jump."),
            new GuideView.Step(1, "Hold feathers.", List.of(FEATHER), BOOTS))),
        new GuideView.Entry("springs", "Items", BOOTS, "Springs", JUMP, 1, "Unlocks with Super Jump I", List.of(
            new GuideView.Recipe(new RecipeView(JUMP, RecipeView.Kind.SHAPELESS, 1, "", 0, List.of(FEATHER, FEATHER), BOOTS)),
            new GuideView.Row("Fits", List.of(BOOTS, FEATHER)))),
        new GuideView.Entry("pads", "Items", FEATHER, "Pads", JUMP, 2, "Unlocks with Super Jump II", List.of(new GuideView.Line("Soft."))),
        new GuideView.Entry("wings", "Items", FEATHER, "Wings", JUMP, 3, "Unlocks with Super Jump III", List.of(new GuideView.Line("Fly.")))));
  }

  private ScreenLayout layout(String screen) {
    return resources.layout().screen(screen, windows.support.lowerSlots());
  }

  private FakePackWindows.Window window() {
    return windows.window(player);
  }

  private MenuButton button(PackSlot slot) {
    return window().button(slot);
  }

  @Test
  void theSkillPageHasTheGuideControlOnlyWhenTheSkillHasAGuide() {
    screens.openSkill(player, AGILITY);
    PackSlot control = layout(PackSkillScreen.SCREEN).slot(PackSkillScreen.GUIDE);
    assertThat(button(control)).isNotNull();
    assertThat(button(control).icon().name()).isEqualTo("Guide");

    server.guides = Map.of();
    screens.openSkill(player, AGILITY);
    assertThat(button(control).action()).isNull();
    assertThat(button(control).icon().name()).isEmpty();
  }

  @Test
  void theGuideControlOpensTheIndexAndBackReturnsToTheSkill() {
    screens.openSkill(player, AGILITY);
    window().click(layout(PackSkillScreen.SCREEN).slot(PackSkillScreen.GUIDE), ClickKind.LEFT);

    assertThat(window().menu.title()).isEqualTo("Guide");
    assertThat(window().surface.titleText()).contains("How to", "Items", "Leap far", "Springs", "Pads", "Unlocks with Super Jump II")
        .doesNotContain("Wings");

    window().click(layout(PackGuideScreen.INDEX).slot("foot.back"), ClickKind.LEFT);
    assertThat(server.routes).containsExactly(new Route.Skill(AGILITY));
    assertThat(window().menu.title()).isEqualTo("Agility");
  }

  @Test
  void anOpenRowOpensItsPageAndALockedRowOpensNothing() {
    screens.openGuide(player, AGILITY, "");
    ScreenLayout index = layout(PackGuideScreen.INDEX);
    PackSlot pads = index.cards().get(4).icon();
    assertThat(button(pads).icon().name()).isEqualTo("Pads");
    assertThat(button(pads).action()).isNull();

    PackSlot springs = index.cards().get(3).icon();
    window().click(springs, ClickKind.LEFT);
    assertThat(window().menu.title()).isEqualTo("Springs");
    assertThat(speaker.heard).contains(MenuSounds.Action.OPEN);

    window().click(layout(PackGuideScreen.SCREEN).slot("foot.back"), ClickKind.LEFT);
    assertThat(window().menu.title()).isEqualTo("Guide");
  }

  @Test
  void aPageDrawsItsRecipeOnTheGridAndItsRowItemsInTheRightHalf() {
    assertThat(screens.openGuide(player, AGILITY, "springs")).isTrue();
    List<PackSlot> rows = layout(PackGuideScreen.SCREEN).slots(PackGuideScreen.ROWS);

    assertThat(button(PackGuideScreen.column(rows.get(0), PackGuideScreen.GRID)).icon().type().toString()).isEqualTo("minecraft:feather");
    MenuButton result = button(PackGuideScreen.column(rows.get(1), PackGuideScreen.RESULT));
    assertThat(result.icon().name()).isEqualTo("Springs");
    assertThat(result.icon().customModelData()).isEqualTo(7);
    assertThat(window().surface.titleText()).contains("Fits");
    assertThat(button(PackGuideScreen.column(rows.get(3), PackGuideScreen.ITEMS)).icon().name()).isEqualTo("Springs");
    assertThat(button(PackGuideScreen.column(rows.get(3), PackGuideScreen.ITEMS + 1)).icon().type().toString()).isEqualTo("minecraft:feather");
  }

  @Test
  void aStepPutsItsItemsAndResultOnTheRowUnderItsText() {
    screens.openGuide(player, AGILITY, "leap");
    List<PackSlot> rows = layout(PackGuideScreen.SCREEN).slots(PackGuideScreen.ROWS);

    assertThat(window().surface.titleText()).contains("Sprint, then jump.", "Hold feathers.");
    assertThat(button(PackGuideScreen.column(rows.get(2), PackGuideScreen.GRID)).icon().amount()).isEqualTo(2);
    assertThat(button(PackGuideScreen.column(rows.get(2), PackGuideScreen.RESULT)).icon().name()).isEqualTo("Springs");
  }

  @Test
  void aLockedPageByRouteShowsOnlyWhatUnlocksItAndAHiddenOneDoesNotOpen() {
    assertThat(screens.openGuide(player, AGILITY, "pads")).isTrue();
    assertThat(window().surface.titleText()).contains("Unlocks with Super Jump II").doesNotContain("Soft.");

    assertThat(screens.openGuide(player, AGILITY, "wings")).isFalse();
    assertThat(screens.openGuide(player, AGILITY, "missing")).isFalse();
    assertThat(screens.openGuide(player, "adapt:rift", "")).isFalse();
  }

  @Test
  void aViewerWithoutThePackGetsNoGuide() {
    book.clear();
    assertThat(screens.openGuide(player, AGILITY, "")).isFalse();
  }

  @Test
  void aLongPageTurnsOverLeavesInTheFoot() {
    List<GuideView.Block> blocks = Collections.nCopies(20, new GuideView.Line("Sprint, then jump."));
    server.guides = Map.of(AGILITY, new GuideView(AGILITY, List.of(new GuideView.Entry("long", "How to", FEATHER, "Long", "", 0, "", blocks))));
    screens.openGuide(player, AGILITY, "long");
    ScreenLayout page = layout(PackGuideScreen.SCREEN);
    assertThat(window().surface.titleText()).contains("1 / 2");

    window().click(page.slot("foot.next"), ClickKind.LEFT);
    assertThat(window().surface.titleText()).contains("2 / 2");
  }

  private static PanelRows.Cell row(String name) {
    return PanelRows.Cell.of(new PanelRows.Row(-1, new MenuButton(MenuIcon.of(Id.minecraft("paper"), name, List.of()), null), TileRole.ENTRY, ""));
  }

  @Test
  void aHeadingSitsRightOverItsFirstRowAcrossTheGapAndTheLeafEnd() {
    PanelRows.Cell how = PanelRows.Cell.heading("How to");
    PanelRows.Cell items = PanelRows.Cell.heading("Items");
    List<PanelRows.Cell> cells = List.of(how, row("a"), row("b"), row("c"), items, row("d"), row("e"), row("f"), row("g"));

    List<List<PanelRows.Cell>> leaves = PackGuideScreen.leaves(cells, 8, 5);

    assertThat(leaves).hasSize(2);
    assertThat(leaves.get(0)).containsExactly(how, cells.get(1), cells.get(2), cells.get(3), null, items, cells.get(5), cells.get(6));
    assertThat(leaves.get(1)).containsExactly(items, cells.get(7), cells.get(8));
    List<List<PanelRows.Cell>> fourPlaces = PackGuideScreen.leaves(List.of(how, cells.get(1), cells.get(2), items, cells.get(3)), 4, -1);
    assertThat(fourPlaces).hasSize(2);
    assertThat(fourPlaces.get(0)).containsExactly(how, cells.get(1), cells.get(2), null);
    assertThat(fourPlaces.get(1)).containsExactly(items, cells.get(3));
  }

  @Test
  void theIndexGapIsTheFirstCardOnTheInventoryRows() {
    assertThat(PackGuideScreen.gap(resources.layout().screen(PackGuideScreen.INDEX, true).cards())).isEqualTo(5);
    assertThat(PackGuideScreen.gap(resources.layout().screen(PackGuideScreen.INDEX, false).cards())).isEqualTo(-1);
  }

  @Test
  void theTopRowsOnlyPagesDrawTheGuideToo() {
    windows.support = PackSupport.NONE;
    assertThat(screens.openGuide(player, AGILITY, "")).isTrue();
    assertThat(screens.openGuide(player, AGILITY, "springs")).isTrue();
    assertThat(window().surface.lower()).isEmpty();
    screens.openSkill(player, AGILITY);
    assertThat(button(layout(PackSkillScreen.SCREEN).slot(PackSkillScreen.GUIDE))).isNotNull();
  }
}

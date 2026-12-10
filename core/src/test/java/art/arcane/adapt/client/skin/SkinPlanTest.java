package art.arcane.adapt.client.skin;

import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.theme.ToneRule;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuIcon;
import art.arcane.adapt.platform.menu.MenuMeta;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class SkinPlanTest {
  private static final MenuIcon STONE = MenuIcon.of(Id.minecraft("stone"), "Stone", List.of());

  @Test
  void containerWindowsMapToTheirOwnGeometry() {
    assertThat(SkinPlan.Window.of(HostMenus.ContainerWindow.chest(4))).isEqualTo(SkinPlan.Window.chest(4));
    assertThat(SkinPlan.Window.of(HostMenus.ContainerWindow.DISPENSER)).isEqualTo(SkinPlan.Window.DISPENSER);
    assertThat(SkinPlan.Window.of(HostMenus.ContainerWindow.HOPPER)).isEqualTo(SkinPlan.Window.HOPPER);
    assertThat(SkinPlan.Window.of(HostMenus.ContainerWindow.STATION)).isEqualTo(SkinPlan.Window.STATION);
    assertThat(SkinPlan.Window.HOPPER.size()).isEqualTo(5);
    assertThat(SkinPlan.Window.HOPPER.cellX(0)).isEqualTo(43);
    assertThat(SkinPlan.Window.HOPPER.hotbarY()).isEqualTo(109);
  }

  @Test
  void eachGridGetsAStoreWellPerSlotInOnePanelAndAStationNoCells() {
    MenuSkin hopper = SkinPlan.Window.HOPPER.skin("test:remote", "rift");

    assertThat(hopper.panels()).containsExactly(new MenuSkin.Panel(0, 0, 5, 1, "", MenuSkin.Tone.PLAIN));
    assertThat(hopper.cells()).hasSize(5).allSatisfy((Integer slot, MenuSkin.Cell cell) -> assertThat(cell.role()).isEqualTo(MenuSkin.Role.STORE));
    assertThat(SkinPlan.Window.HOPPER.fits(hopper)).isTrue();
    assertThat(SkinPlan.Window.chest(2).skin("test:remote", "rift")).isEqualTo(MenuSkin.storage("test:remote", "rift", 2));
    assertThat(SkinPlan.Window.DISPENSER.skin("test:remote", "rift")).isEqualTo(MenuSkin.dispenserStorage("test:remote", "rift"));
    MenuSkin station = SkinPlan.Window.STATION.skin("test:remote", "rift");
    assertThat(station.panels()).isEmpty();
    assertThat(station.cells()).isEmpty();
    assertThat(SkinPlan.Window.STATION.fits(station)).isTrue();
    assertThat(SkinPlan.Window.STATION.fits(MenuSkin.storage("test:remote", "rift", 1))).isFalse();
  }

  @Test
  void aStationKeepsItsVanillaArtUnderTheKitHeaderAndTitle() {
    SkinPlan.Steps steps = SkinPlan.plan(SkinPlan.Window.STATION.skin("test:remote", "rift"), SkinPlan.Window.STATION, "Portable Loom",
        Map.of(), PageTone.LIGHT);

    assertThat(steps.sprites()).containsExactly(new SkinPlan.Sprite(SkinPlan.PANEL, -SkinPlan.PAGE_MARGIN, -SkinPlan.HEADER_HEIGHT,
        176 + (2 * SkinPlan.PAGE_MARGIN), SkinPlan.HEADER_HEIGHT, -1));
    assertThat(steps.texts()).extracting(SkinPlan.Text::text, SkinPlan.Text::y).containsExactly(tuple("Portable Loom", SkinPlan.TITLE_Y));
    assertThat(steps.hidden()).isEmpty();
    assertThat(steps.height()).isEqualTo(166);
  }

  @Test
  void aHopperPageCoversItsWindowWithWellsOnItsRow() {
    SkinPlan.Steps steps = SkinPlan.plan(SkinPlan.Window.HOPPER.skin("test:remote", "rift"), SkinPlan.Window.HOPPER, "Rift Access",
        SkinPlan.Window.HOPPER.skin("test:remote", "rift").cells(), PageTone.LIGHT);

    assertThat(steps.sprites().getFirst().piece()).isEqualTo(SkinPlan.PAGE);
    assertThat(steps.sprites().getFirst().height()).isEqualTo(133 + (2 * SkinPlan.PAGE_MARGIN));
    assertThat(steps.sprites()).filteredOn((SkinPlan.Sprite sprite) -> sprite.y() == 19 && sprite.piece().equals(SkinPlan.STORE))
        .extracting(SkinPlan.Sprite::x).containsExactly(43, 61, 79, 97, 115);
  }

  @Test
  void storageWindowsOfTwoToSixRowsAreChestsNineSlotsADispenserAndOthersNothing() {
    assertThat(SkinPlan.Window.storage(9)).isEqualTo(SkinPlan.Window.DISPENSER);
    assertThat(SkinPlan.Window.storage(18)).isEqualTo(SkinPlan.Window.chest(2));
    assertThat(SkinPlan.Window.storage(27)).isEqualTo(SkinPlan.Window.chest(3));
    assertThat(SkinPlan.Window.storage(54)).isEqualTo(SkinPlan.Window.chest(6));
    assertThat(SkinPlan.Window.storage(0)).isNull();
    assertThat(SkinPlan.Window.storage(20)).isNull();
    assertThat(SkinPlan.Window.storage(63)).isNull();
  }

  @Test
  void theDispenserWindowMatchesVanillasThreeByThreeLayout() {
    SkinPlan.Window window = SkinPlan.Window.DISPENSER;

    assertThat(window.size()).isEqualTo(9);
    assertThat(window.height()).isEqualTo(166);
    assertThat(window.cellX(0) + 1).isEqualTo(62);
    assertThat(window.cellY(0) + 1).isEqualTo(17);
    assertThat(window.inventoryY()).isEqualTo(84);
    assertThat(window.hotbarY()).isEqualTo(142);
    assertThat(window.slot(2, 1)).isEqualTo(7);
    SkinPlan.Window chest = SkinPlan.Window.chest(3);
    assertThat(chest.height()).isEqualTo(SkinPlan.containerHeight(3));
    assertThat(chest.inventoryY()).isEqualTo(SkinPlan.inventoryY(3));
    assertThat(chest.hotbarY()).isEqualTo(SkinPlan.hotbarY(3));
  }

  @Test
  void onlySkinsLaidOutOnTheWindowsGridFitIt() {
    MenuSkin dispenser = MenuSkin.dispenserStorage("test:bag", "crafting");
    MenuSkin chest = MenuSkin.storage("test:bag", "crafting", 3);

    assertThat(SkinPlan.Window.DISPENSER.fits(dispenser)).isTrue();
    assertThat(SkinPlan.Window.DISPENSER.fits(chest)).isFalse();
    assertThat(SkinPlan.Window.DISPENSER.fits(MenuSkin.builder("test:bag", "crafting")
        .label(0, 0, 4, "Wide", MenuSkin.Tone.PLAIN, MenuSkin.Align.LEFT).build())).isFalse();
    assertThat(SkinPlan.Window.chest(3).fits(chest)).isTrue();
  }

  @Test
  void aDispenserSkinFramesItsNineRealSlotsOnTheThreeByThreeGridUnderACentredTitle() {
    MenuSkin skin = MenuSkin.dispenserStorage("test:bag", "crafting");
    SkinPlan.Window window = SkinPlan.Window.DISPENSER;

    SkinPlan.Steps steps = SkinPlan.plan(skin, window, "Backpack", skin.cells(), PageTone.DARK);

    assertThat(steps.width()).isEqualTo(176);
    assertThat(steps.height()).isEqualTo(166);
    assertThat(steps.hidden()).isEmpty();
    assertThat(steps.sprites().get(0)).isEqualTo(new SkinPlan.Sprite(SkinPlan.PAGE, -4, -4, 184, 174, -1));
    for (int slot = 0; slot < 9; slot++) {
      int x = 61 + ((slot % 3) * SkinPlan.CELL);
      int y = 16 + ((slot / 3) * SkinPlan.CELL);
      assertThat(steps.sprites()).contains(new SkinPlan.Sprite(SkinPlan.STORE, x, y, SkinPlan.CELL, SkinPlan.CELL, -1));
    }
    assertThat(steps.sprites()).filteredOn((SkinPlan.Sprite sprite) -> sprite.piece().equals(SkinPlan.PANEL))
        .containsExactly(new SkinPlan.Sprite(SkinPlan.PANEL, 59, 14, 58, 58, -1));
    assertThat(steps.sprites()).contains(new SkinPlan.Sprite(SkinPlan.STORE, 7, 83, 18, 18, -1),
        new SkinPlan.Sprite(SkinPlan.STORE, 151, 119, 18, 18, -1), new SkinPlan.Sprite(SkinPlan.STORE, 7, 141, 18, 18, -1));
    assertThat(steps.sprites().stream().filter((SkinPlan.Sprite sprite) -> sprite.piece().equals(SkinPlan.STORE)).count())
        .isEqualTo(9 + 36);
    assertThat(steps.texts()).singleElement().satisfies((SkinPlan.Text title) -> {
      assertThat(title.text()).isEqualTo("Backpack");
      assertThat(title.align()).isEqualTo(MenuSkin.Align.CENTER);
      assertThat(title.y()).isEqualTo(SkinPlan.TITLE_Y);
      assertThat(title.colour()).isEqualTo(SkinPlan.ink(SkinPlan.Ink.TITLE, PageTone.DARK));
    });
  }

  @Test
  void aStorageSkinFramesEveryRealSlotAndHidesNoItem() {
    for (int rows = 2; rows <= ChestMenu.MAX_ROWS; rows++) {
      MenuSkin skin = MenuSkin.storage("test:bag", "crafting", rows);

      SkinPlan.Steps steps = SkinPlan.plan(skin, rows, "Backpack", skin.cells(), PageTone.LIGHT);

      assertThat(steps.hidden()).isEmpty();
      for (int slot = 0; slot < rows * ChestMenu.COLUMNS; slot++) {
        int x = SkinPlan.cellX(slot % ChestMenu.COLUMNS);
        int y = SkinPlan.CHEST_Y - 1 + ((slot / ChestMenu.COLUMNS) * SkinPlan.CELL);
        assertThat(steps.sprites()).contains(new SkinPlan.Sprite(SkinPlan.STORE, x, y, SkinPlan.CELL, SkinPlan.CELL, -1));
      }
      int panelHeight = (rows * SkinPlan.CELL) + (2 * SkinPlan.PANEL_REACH);
      assertThat(steps.sprites()).filteredOn((SkinPlan.Sprite sprite) -> sprite.piece().equals(SkinPlan.PANEL))
          .singleElement().extracting(SkinPlan.Sprite::height).isEqualTo(panelHeight);
      assertThat(steps.texts()).first().extracting(SkinPlan.Text::text).isEqualTo("Backpack");
    }
  }

  @Test
  void undeclaredSlotsFollowTheirButtons() {
    ChestMenu menu = ChestMenu.builder("Golem", 1)
        .set(0, MenuButton.display(STONE))
        .set(1, new MenuButton(STONE, (MenuClick click) -> { }))
        .set(2, MenuButton.display(STONE).withMeta(MenuMeta.role(MenuRole.DECORATION)))
        .set(3, new MenuButton(STONE, (MenuClick click) -> { }))
        .skin(MenuSkin.builder("test:golem", "golemancy").cell(3, MenuSkin.Cell.of(MenuSkin.Role.SOCKET)).build())
        .build();

    Map<Integer, MenuSkin.Cell> cells = SkinPlan.cells(menu);

    assertThat(cells).containsOnly(Map.entry(0, MenuSkin.Cell.of(MenuSkin.Role.SHOW)),
        Map.entry(1, MenuSkin.Cell.of(MenuSkin.Role.BUTTON)), Map.entry(2, MenuSkin.Cell.of(MenuSkin.Role.NONE)),
        Map.entry(3, MenuSkin.Cell.of(MenuSkin.Role.SOCKET)));
    assertThat(SkinPlan.resolved(menu).cells()).isEqualTo(cells);
  }

  @Test
  void wellsSitUnderTheRealSlotsAndGhostsHideTheirIcon() {
    MenuSkin skin = MenuSkin.builder("test:golem", "golemancy").build();
    Map<Integer, MenuSkin.Cell> cells = Map.of(10, new MenuSkin.Cell(MenuSkin.Role.SOCKET, MenuSkin.Tone.WARNING, "core"));

    SkinPlan.Steps steps = SkinPlan.plan(skin, 2, "Golem", cells, PageTone.LIGHT);

    assertThat(steps.height()).isEqualTo(150);
    assertThat(steps.sprites()).contains(new SkinPlan.Sprite(SkinPlan.WELL, 25, 35, 18, 18, -1));
    assertThat(steps.sprites()).anyMatch((SkinPlan.Sprite sprite) -> sprite.piece().equals(SkinPlan.RIM)
        && sprite.x() == 25 && sprite.y() == 35);
    assertThat(steps.sprites()).anyMatch((SkinPlan.Sprite sprite) -> sprite.piece().equals("ghost/core")
        && sprite.x() == 26 && sprite.y() == 36);
    assertThat(steps.hidden()).containsExactly(10);
    assertThat(steps.sprites().stream().filter((SkinPlan.Sprite sprite) -> sprite.piece().equals(SkinPlan.STORE)).count())
        .isEqualTo(36);
    assertThat(SkinPlan.inventoryY(2)).isEqualTo(67);
    assertThat(SkinPlan.hotbarY(2)).isEqualTo(125);
    assertThat(steps.sprites()).contains(new SkinPlan.Sprite(SkinPlan.STORE, 7, 124, 18, 18, -1));
  }

  @Test
  void panelsReachPastTheirCellsAndHeadingsSitInTheRowAbove() {
    MenuSkin skin = MenuSkin.builder("test:golem", "golemancy").panel(0, 2, 3, 1, "Cores").panel(4, 0, 5, 1, "Orders").build();

    SkinPlan.Steps steps = SkinPlan.plan(skin, 3, "", Map.of(), PageTone.LIGHT);

    assertThat(steps.sprites()).contains(new SkinPlan.Sprite(SkinPlan.PANEL, 5, 51, 58, 22, -1));
    assertThat(steps.texts()).extracting(SkinPlan.Text::text, SkinPlan.Text::y)
        .containsExactly(tuple("Cores", SkinPlan.textY(1)), tuple("Orders", SkinPlan.TITLE_Y));
  }

  @Test
  void aLabelMayWrapIntoTheFreeRowsBelowIt() {
    MenuSkin skin = MenuSkin.builder("test:confirm", "golemancy")
        .label(0, 0, 9, "Release this golem for good?", MenuSkin.Tone.PLAIN, MenuSkin.Align.CENTER)
        .label(1, 2, 3, "Release", MenuSkin.Tone.BROKEN, MenuSkin.Align.LEFT)
        .build();
    Map<Integer, MenuSkin.Cell> cells = Map.of(0, MenuSkin.Cell.of(MenuSkin.Role.NONE), 18, MenuSkin.Cell.of(MenuSkin.Role.BUTTON));

    SkinPlan.Steps steps = SkinPlan.plan(skin, 3, "", cells, PageTone.LIGHT);

    assertThat(steps.texts()).extracting(SkinPlan.Text::text, SkinPlan.Text::y, SkinPlan.Text::lines)
        .containsExactly(tuple("Release this golem for good?", SkinPlan.textY(0), 3), tuple("Release", SkinPlan.textY(2), 1));
    int lastLine = SkinPlan.textY(0) + (2 * SkinPlan.LINE_PITCH) + SkinPlan.TEXT_HEIGHT;
    assertThat(lastLine).isLessThanOrEqualTo(SkinPlan.CHEST_Y + (2 * SkinPlan.CELL) - 1);
  }

  @Test
  void aLabelKeepsToItsRowAboveAWellAPanelOrAnotherLabel() {
    MenuSkin skin = MenuSkin.builder("test:golem", "golemancy")
        .label(0, 0, 3, "Over a well", MenuSkin.Tone.PLAIN, MenuSkin.Align.LEFT)
        .label(3, 0, 3, "Over a label", MenuSkin.Tone.PLAIN, MenuSkin.Align.LEFT)
        .label(3, 1, 3, "Under", MenuSkin.Tone.PLAIN, MenuSkin.Align.LEFT)
        .label(6, 0, 3, "Over a heading", MenuSkin.Tone.PLAIN, MenuSkin.Align.LEFT)
        .panel(6, 2, 3, 1, "Cores")
        .label(0, 2, 3, "Last row", MenuSkin.Tone.PLAIN, MenuSkin.Align.LEFT)
        .build();
    Map<Integer, MenuSkin.Cell> cells = Map.of(10, MenuSkin.Cell.of(MenuSkin.Role.SOCKET), 21, MenuSkin.Cell.of(MenuSkin.Role.BUTTON));

    SkinPlan.Steps steps = SkinPlan.plan(skin, 3, "", cells, PageTone.LIGHT);

    assertThat(steps.texts()).hasSize(6);
    assertThat(steps.texts()).allSatisfy((SkinPlan.Text text) -> assertThat(text.lines()).as(text.text()).isEqualTo(1));
  }

  @Test
  void aNoteSitsAtTheRightEndOfTheTitleLine() {
    MenuSkin skin = MenuSkin.builder("test:bag", "crafting").note("3/9").build();

    SkinPlan.Steps steps = SkinPlan.plan(skin, 1, "Backpack", Map.of(), PageTone.LIGHT);

    assertThat(steps.texts()).extracting(SkinPlan.Text::text, SkinPlan.Text::y, SkinPlan.Text::align)
        .containsExactly(tuple("Backpack", SkinPlan.TITLE_Y, MenuSkin.Align.LEFT), tuple("3/9", SkinPlan.TITLE_Y, MenuSkin.Align.RIGHT));
  }

  @Test
  void trailingRowsOfAbsentCellsAreLeftOffTheWindowAsDrawn() {
    MenuSkin.Builder grown = MenuSkin.builder("test:bag", "crafting");
    MenuSkin.Builder gapped = MenuSkin.builder("test:bag", "crafting");
    MenuSkin.Builder empty = MenuSkin.builder("test:bag", "crafting");
    for (int slot = 0; slot < 54; slot++) {
      grown.cell(slot, MenuSkin.Cell.of(slot < 18 ? MenuSkin.Role.STORE : MenuSkin.Role.ABSENT));
      gapped.cell(slot, MenuSkin.Cell.of(slot >= 9 && slot < 18 ? MenuSkin.Role.ABSENT : MenuSkin.Role.STORE));
      empty.cell(slot, MenuSkin.Cell.of(MenuSkin.Role.ABSENT));
    }

    assertThat(SkinPlan.Window.chest(6).shown(grown.build())).isEqualTo(SkinPlan.Window.chest(2));
    assertThat(SkinPlan.Window.chest(6).shown(gapped.build())).isEqualTo(SkinPlan.Window.chest(6));
    assertThat(SkinPlan.Window.chest(6).shown(empty.build())).isEqualTo(SkinPlan.Window.chest(1));
    assertThat(SkinPlan.Window.DISPENSER.shown(MenuSkin.dispenserStorage("test:bag", "crafting"))).isEqualTo(SkinPlan.Window.DISPENSER);
  }

  @Test
  void anAbsentCellInsideTheWindowIsPageLikeBackground() {
    MenuSkin skin = MenuSkin.builder("test:bag", "crafting").cell(4, MenuSkin.Cell.of(MenuSkin.Role.ABSENT)).build();

    SkinPlan.Steps steps = SkinPlan.plan(skin, 1, "", skin.cells(), PageTone.LIGHT);

    assertThat(steps.hidden()).containsExactly(4);
    assertThat(steps.sprites()).noneMatch((SkinPlan.Sprite sprite) -> sprite.y() == SkinPlan.Window.chest(1).cellY(0)
        && sprite.x() == SkinPlan.Window.chest(1).cellX(4));
  }

  @Test
  void theTitleDropsItsChestColourCodes() {
    SkinPlan.Steps steps = SkinPlan.plan(MenuSkin.builder("test:confirm", "golemancy").build(), 1, "\u00A77Confirm", Map.of(),
        PageTone.LIGHT);

    assertThat(steps.texts().getFirst().text()).isEqualTo("Confirm");
    assertThat(steps.texts().getFirst().colour()).isEqualTo(SkinPlan.ink(SkinPlan.Ink.TITLE, PageTone.LIGHT));
  }

  @Test
  void everyInkReadsOnEveryPaperInBothTones() {
    for (PageTone tone : PageTone.values()) {
      for (int paper : SkinPlan.papers(tone)) {
        for (SkinPlan.Ink ink : SkinPlan.Ink.values()) {
          assertThat(ToneRule.contrast(SkinPlan.ink(ink, tone), paper)).as(ink + " " + tone).isGreaterThanOrEqualTo(4.5);
        }
        for (MenuSkin.Tone state : List.of(MenuSkin.Tone.ACTIVE, MenuSkin.Tone.IDLE, MenuSkin.Tone.WARNING,
            MenuSkin.Tone.BROKEN)) {
          assertThat(ToneRule.contrast(SkinPlan.tint(state, tone), paper)).as(state + " " + tone)
              .isGreaterThanOrEqualTo(4.5);
        }
      }
    }
  }
}

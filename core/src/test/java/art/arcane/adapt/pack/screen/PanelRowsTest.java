package art.arcane.adapt.pack.screen;

import art.arcane.adapt.client.protocol.TileRole;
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
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PanelRowsTest {
  private static final MenuButton PANE = new MenuButton(MenuIcon.of(Id.minecraft("black_stained_glass_pane"), " ", List.of()), null)
      .withMeta(MenuMeta.role(MenuRole.DECORATION));

  @Test
  void aMenuSplitsIntoSubjectControlsRowsAndFoot() {
    ChestMenu menu = ChestMenu.builder("Atlas", 3).layout(MenuLayout.LIST)
        .set(0, button("book", "Atlas", MenuRole.HEADER, ""))
        .set(1, PANE)
        .set(4, button("compass", "Search", MenuRole.ACTION, ""))
        .set(9, button("map", "Village", MenuRole.ENTRY, "Structures"))
        .set(10, button("grass_block", "Plains", MenuRole.ENTRY, "Biomes"))
        .set(18, nav("back"))
        .set(22, nav("page-info"))
        .set(26, nav("next"))
        .build();

    PanelRows rows = PanelRows.of(menu);

    assertThat(rows.header().slot()).isEqualTo(0);
    assertThat(rows.actions()).extracting(PanelRows.Row::slot).containsExactly(4);
    assertThat(rows.rows()).extracting(PanelRows.Row::slot).containsExactly(9, 10);
    assertThat(rows.chrome()).containsOnlyKeys("back", "next");
    assertThat(rows.empty()).isNull();
    assertThat(rows.form()).isFalse();
    assertThat(rows.cells()).extracting(PanelRows.Cell::heading).containsExactly("Structures", null, "Biomes", null);
  }

  @Test
  void aLoneFactIsTheEmptyState() {
    ChestMenu menu = ChestMenu.builder("Anchors", 1).layout(MenuLayout.LIST)
        .set(4, MenuButton.display(MenuIcon.of(Id.minecraft("paper"), "No anchors", List.of()))).build();

    PanelRows rows = PanelRows.of(menu);

    assertThat(rows.empty().slot()).isEqualTo(4);
    assertThat(rows.rows()).isEmpty();
  }

  @Test
  void declaredListsAndFormsGetThePanelAndEverythingElseTheLedger() {
    ChestMenu form = ChestMenu.builder("Settings", 1).layout(MenuLayout.FORM)
        .set(1, new MenuButton(MenuIcon.of(Id.minecraft("lever"), "Effects", List.of()), (MenuClick click) -> { })
            .withHint(MenuHint.toggle(true))).build();
    ChestMenu grid = ChestMenu.builder("Grid", 1).layout(MenuLayout.GRID).set(0, button("stone", "Stone", MenuRole.ENTRY, "")).build();
    ChestMenu unnamed = ChestMenu.builder("Tiles", 1).set(0, new MenuButton(MenuIcon.of(Id.minecraft("stone"), "", List.of()),
        (MenuClick click) -> { })).build();

    assertThat(PanelRows.of(form).form()).isTrue();
    assertThat(PanelRows.applies(form)).isTrue();
    assertThat(PanelRows.applies(grid)).isFalse();
    assertThat(PanelRows.applies(unnamed)).isFalse();
    assertThat(PanelRows.applies(grid.toBuilder().layout(null).theme(Id.adapt("rift")).build())).isTrue();
    assertThat(PanelRows.applies(form.toBuilder().freePlayerInventory(true).build())).isFalse();
    assertThat(PanelRows.of(form.toBuilder().layout(null).build()).form()).isTrue();
  }

  @Test
  void leavesFillEachColumnAndNeverEndAColumnOnAHeading() {
    List<PanelRows.Cell> cells = new ArrayList<>();
    cells.add(PanelRows.Cell.heading("A"));
    for (int index = 0; index < 2; index++) {
      cells.add(PanelRows.Cell.of(row(index, "A")));
    }
    cells.add(PanelRows.Cell.heading("B"));
    for (int index = 0; index < 6; index++) {
      cells.add(PanelRows.Cell.of(row(10 + index, "B")));
    }

    List<List<PanelRows.Cell>> leaves = PanelRows.leaves(cells, 2, 4);

    assertThat(leaves).hasSize(2);
    List<PanelRows.Cell> first = leaves.get(0);
    assertThat(first).hasSize(8);
    assertThat(first.get(3)).isNull();
    assertThat(first.get(4).heading()).isEqualTo("B");
    assertThat(leaves.get(1).get(0).heading()).isEqualTo("B");
    assertThat(leaves.get(1)).hasSize(4);
  }

  @Test
  void aListThatFitsOneLeafIsSharedEvenlyBetweenTheColumns() {
    List<PanelRows.Cell> cells = new ArrayList<>();
    for (int index = 0; index < 6; index++) {
      cells.add(PanelRows.Cell.of(row(index, "")));
    }

    List<List<PanelRows.Cell>> leaves = PanelRows.leaves(cells, 2, 8);

    assertThat(leaves).hasSize(1);
    List<PanelRows.Cell> leaf = leaves.get(0);
    assertThat(leaf.get(2).row().slot()).isEqualTo(2);
    assertThat(leaf.get(3)).isNull();
    assertThat(leaf.get(8).row().slot()).isEqualTo(3);
    assertThat(leaf.get(10).row().slot()).isEqualTo(5);
  }

  @Test
  void anEmptyMenuStillHasOneLeaf() {
    assertThat(PanelRows.leaves(List.of(), 2, 8)).containsExactly(List.of());
  }

  @Test
  void aRowClicksThroughWithItsOwnSlotAndTheCallersSession() {
    List<MenuClick> clicks = new ArrayList<>();
    MenuButton button = new MenuButton(MenuIcon.of(Id.minecraft("stone"), "Stone", List.of()), clicks::add);
    PanelRows.Row row = new PanelRows.Row(31, button, TileRole.ENTRY, "");
    MenuSession exposed = null;

    PackPanelPage.bound(row, exposed).click(new MenuClick(null, null, 3, ClickKind.RIGHT));

    assertThat(clicks).singleElement().satisfies((MenuClick click) -> {
      assertThat(click.slot()).isEqualTo(31);
      assertThat(click.kind()).isEqualTo(ClickKind.RIGHT);
    });
    assertThat(PackPanelPage.bound(new PanelRows.Row(1, MenuButton.display(button.icon()), TileRole.INFO, ""),
        exposed)).isNull();
  }

  private static PanelRows.Row row(int slot, String section) {
    return new PanelRows.Row(slot, button("stone", "Row " + slot, MenuRole.ENTRY, section), TileRole.ENTRY,
        section);
  }

  private static MenuButton button(String item, String name, MenuRole role, String section) {
    return new MenuButton(MenuIcon.of(Id.minecraft(item), name, List.of()), (MenuClick click) -> { })
        .withMeta(MenuMeta.role(role).withSection(section));
  }

  private static MenuButton nav(String target) {
    return new MenuButton(MenuIcon.of(Id.minecraft("arrow"), target, List.of()), (MenuClick click) -> { })
        .withHint(MenuHint.navigation(target));
  }
}

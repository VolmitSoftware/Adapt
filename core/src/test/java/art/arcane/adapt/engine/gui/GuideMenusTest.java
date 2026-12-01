package art.arcane.adapt.engine.gui;

import art.arcane.adapt.client.view.GuideView;
import art.arcane.adapt.client.view.RecipeView;
import art.arcane.adapt.util.common.inventorygui.GuiFrame;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class GuideMenusTest {
  private static GuiFrame.Cell<GuideMenus.Piece> at(GuiFrame.Page<GuideMenus.Piece> page, int row, int column) {
    for (GuiFrame.Cell<GuideMenus.Piece> cell : page.cells()) {
      if (cell.row() == row && cell.column() == column) {
        return cell;
      }
    }
    return null;
  }

  private static List<String> ids(GuiFrame.Page<GuideMenus.Listed> page) {
    List<String> ids = new ArrayList<>();
    for (GuideMenus.Listed listed : page.items()) {
      ids.add(listed.entry().id());
    }
    return ids;
  }

  @Test
  void theIndexListsEachSectionOnItsOwnRowsUnderAHeading() {
    GuideMenus.Index index = GuideMenus.index(GuideFixture.guide(), GuideFixture.player());

    assertThat(index.sections()).containsExactly("How to", "Items", "Progress");
    GuiFrame.Page<GuideMenus.Listed> page = index.layout().page(0);
    assertThat(index.layout().pageCount()).isEqualTo(1);
    assertThat(index.layout().bodyRows()).isEqualTo(3);
    assertThat(ids(page)).containsExactly("build", "role", "gather", "crook", "blank-core", "gatherer-core", "blank-node", "unlocks");
    assertThat(page.cells()).filteredOn(GuiFrame.Cell::heading)
        .extracting(GuiFrame.Cell::row, GuiFrame.Cell::column, GuiFrame.Cell::group)
        .containsExactly(tuple(0, 0, 0), tuple(1, 0, 1),
            tuple(2, 0, 2));
  }

  @Test
  void lockedPagesAreListedAsLockedAndHiddenPagesAreLeftOut() {
    GuideMenus.Index index = GuideMenus.index(GuideFixture.guide(), GuideFixture.player());
    List<String> locked = new ArrayList<>();
    for (GuideMenus.Listed listed : index.layout().page(0).items()) {
      if (listed.locked()) {
        locked.add(listed.entry().id());
      }
    }
    assertThat(locked).containsExactly("gather", "gatherer-core", "blank-node");

    GuideView.Entry deep = new GuideView.Entry("heart", "Items", RecipeView.Item.NONE, "Heart", GuideFixture.BINDING, 3, "", List.of());
    GuideView guide = new GuideView(GuideFixture.SKILL, List.of(GuideFixture.entry("build"), deep));
    assertThat(ids(GuideMenus.index(guide, GuideFixture.player()).layout().page(0))).containsExactly("build");
  }

  @Test
  void onlyAnOpenPageOpensByItsId() {
    assertThat(GuideMenus.openable(GuideFixture.guide(), GuideFixture.player(), "crook")).isNotNull();
    assertThat(GuideMenus.openable(GuideFixture.guide(), GuideFixture.player(), "gather")).isNull();
    assertThat(GuideMenus.openable(GuideFixture.guide(), GuideFixture.player(), "")).isNull();
    assertThat(GuideMenus.openable(GuideFixture.guide(), GuideFixture.player(), "missing")).isNull();
    assertThat(GuideMenus.openable(GuideFixture.guide(), GuideFixture.player(Map.of(), true), "gather")).isNotNull();
  }

  @Test
  void aRecipeIsAThreeByThreeGridWithAnArrowAndTheResultOnItsMiddleRow() {
    GuiFrame.Layout<GuideMenus.Piece> layout = GuideMenus.page(GuideFixture.entry("crook"));

    assertThat(layout.pageCount()).isEqualTo(1);
    assertThat(layout.bodyRows()).isEqualTo(3);
    GuiFrame.Page<GuideMenus.Piece> page = layout.page(0);
    for (int row = 0; row < 3; row++) {
      for (int column = GuideMenus.GRID_COLUMN; column < GuideMenus.GRID_COLUMN + 3; column++) {
        assertThat(at(page, row, column).item().kind()).isEqualTo(GuideMenus.Kind.INGREDIENT);
      }
    }
    assertThat(at(page, 0, 2).item().item().empty()).isTrue();
    assertThat(at(page, 0, 3).item().item().icon().itemId()).isEqualTo("minecraft:amethyst_shard");
    assertThat(at(page, 1, 3).item().item().icon().itemId()).isEqualTo("minecraft:iron_hoe");
    assertThat(at(page, 2, 3).item().item().icon().itemId()).isEqualTo("minecraft:copper_ingot");
    assertThat(at(page, 1, GuideMenus.ARROW_COLUMN).item().kind()).isEqualTo(GuideMenus.Kind.ARROW);
    GuideMenus.Piece result = at(page, 1, GuideMenus.RESULT_COLUMN).item();
    assertThat(result.kind()).isEqualTo(GuideMenus.Kind.RESULT);
    assertThat(result.item().name()).isEqualTo("Artificer's Crook");
    assertThat(page.cells()).hasSize(11);
    assertThat(GuideMenus.lines(GuideFixture.entry("crook")))
        .containsExactly("Right-click your golem to open its window. Sneak and right-click a node to edit it.");
  }

  @Test
  void aStationRecipeSetsItsCentreInAPlusWithTheStationBlockBesideIt() {
    RecipeView infusion = GuideFixture.recipes().get(3);
    GuiFrame.Page<GuideMenus.Piece> page = GuideMenus.recipes(List.of(infusion)).page(0);

    int centre = GuideMenus.GRID_COLUMN + 1;
    assertThat(at(page, 1, GuideMenus.STATION_COLUMN).item().kind()).isEqualTo(GuideMenus.Kind.STATION);
    assertThat(at(page, 1, GuideMenus.STATION_COLUMN).item().item().icon().itemId()).isEqualTo("minecraft:lodestone");
    assertThat(at(page, 1, centre).item().item().icon().itemId()).isEqualTo("minecraft:heart_of_the_sea");
    assertThat(at(page, 0, centre).item().item().icon().itemId()).isEqualTo("minecraft:diamond_block");
    assertThat(at(page, 1, centre + 1).item().item().icon().itemId()).isEqualTo("minecraft:iron_block");
    assertThat(at(page, 2, centre).item().item().icon().itemId()).isEqualTo("minecraft:copper_block");
    assertThat(at(page, 1, centre - 1).item().item().icon().itemId()).isEqualTo("minecraft:snow_block");
    assertThat(at(page, 0, centre - 1)).as("corners stay empty").isNull();
    assertThat(at(page, 1, GuideMenus.RESULT_COLUMN).item().kind()).isEqualTo(GuideMenus.Kind.RESULT);
    assertThat(page.cells()).hasSize(8);
  }

  @Test
  void aNarrowShapedRecipeKeepsItsShapeInTheTopLeftOfTheGrid() {
    RecipeView.Item stick = GuideFixture.item("minecraft:stick", 1);
    RecipeView recipe = new RecipeView("a", RecipeView.Kind.SHAPED, 1, "", 1, List.of(stick, stick), stick);
    GuiFrame.Page<GuideMenus.Piece> page = GuideMenus.page(page(new GuideView.Recipe(recipe))).page(0);

    assertThat(at(page, 0, 2).item().item().empty()).isFalse();
    assertThat(at(page, 1, 2).item().item().empty()).isFalse();
    assertThat(at(page, 2, 2).item().item().empty()).isTrue();
    assertThat(at(page, 0, 3).item().item().empty()).isTrue();
  }

  @Test
  void aFurnaceRecipeIsOneRowBesideItsFurnace() {
    RecipeView recipe = new RecipeView("a", RecipeView.Kind.COOKING, 1, "", 1, List.of(GuideFixture.item("minecraft:iron_ore", 1),
        GuideFixture.item("minecraft:furnace", 1)), GuideFixture.item("minecraft:iron_ingot", 1));
    GuiFrame.Layout<GuideMenus.Piece> layout = GuideMenus.page(page(new GuideView.Recipe(recipe)));

    assertThat(layout.bodyRows()).isEqualTo(1);
    assertThat(layout.page(0).cells()).extracting(GuiFrame.Cell::column).containsExactly(1, 2, 3, 4);
    assertThat(at(layout.page(0), 0, GuideMenus.STATION_COLUMN).item().item().icon().itemId()).isEqualTo("minecraft:furnace");
  }

  @Test
  void eachStepIsARowOfItsNumberItsItemsAndItsResult() {
    GuiFrame.Layout<GuideMenus.Piece> layout = GuideMenus.page(GuideFixture.entry("build"));

    assertThat(layout.pageCount()).isEqualTo(1);
    assertThat(layout.bodyRows()).isEqualTo(3);
    GuiFrame.Page<GuideMenus.Piece> page = layout.page(0);
    GuideMenus.Piece first = at(page, 0, 0).item();
    assertThat(first.kind()).isEqualTo(GuideMenus.Kind.STEP);
    assertThat(first.number()).isEqualTo(1);
    assertThat(first.text()).isEqualTo("Stand four iron blocks in a T.");
    assertThat(at(page, 0, 1).item().item().count()).isEqualTo(4);
    assertThat(at(page, 0, 2)).isNull();
    assertThat(at(page, 1, 2).item().kind()).isEqualTo(GuideMenus.Kind.ARROW);
    assertThat(at(page, 1, 3).item().kind()).isEqualTo(GuideMenus.Kind.RESULT);
    assertThat(at(page, 2, 0).item().number()).isEqualTo(3);
    assertThat(at(page, 2, 3).item().item().name()).isEqualTo("Iron Golem");
    assertThat(GuideMenus.lines(GuideFixture.entry("build"))).hasSize(2);
  }

  @Test
  void aRowIsItsLabelThenItsItems() {
    GuiFrame.Page<GuideMenus.Piece> page = GuideMenus.page(GuideFixture.entry("blank-core")).page(0);

    GuideMenus.Piece label = at(page, 3, 0).item();
    assertThat(label.kind()).isEqualTo(GuideMenus.Kind.LABEL);
    assertThat(label.text()).isEqualTo("Fits");
    assertThat(at(page, 3, 4).item().item().name()).isEqualTo("Bone Golem");
  }

  @Test
  void blocksThatDoNotFitMoveWholeToTheNextPage() {
    GuideView.Recipe recipe = (GuideView.Recipe) GuideFixture.entry("crook").blocks().get(0);
    GuiFrame.Layout<GuideMenus.Piece> layout = GuideMenus.page(page(recipe, recipe));

    assertThat(layout.pageCount()).isEqualTo(2);
    assertThat(layout.bodyRows()).isEqualTo(3);
    assertThat(layout.page(1).cells()).allMatch((GuiFrame.Cell<GuideMenus.Piece> cell) -> cell.row() < 3);
  }

  @Test
  void aLongRowWrapsUnderItsLabelAndOnlyAnOversizedBlockSplits() {
    List<RecipeView.Item> many = new ArrayList<>();
    for (int index = 0; index < 40; index++) {
      many.add(GuideFixture.item("minecraft:stone", 1));
    }
    GuiFrame.Layout<GuideMenus.Piece> layout = GuideMenus.page(page(new GuideView.Row("Fits", many)));

    assertThat(layout.pageCount()).isEqualTo(2);
    GuiFrame.Page<GuideMenus.Piece> first = layout.page(0);
    assertThat(first.rows()).isEqualTo(4);
    assertThat(at(first, 1, 0)).isNull();
    assertThat(at(first, 1, 1).item().kind()).isEqualTo(GuideMenus.Kind.ITEM);
    assertThat(at(first, 0, 8)).isNotNull();
    assertThat(layout.page(1).cells()).hasSize(8);
  }

  @Test
  void aStepWithManyItemsWrapsItsArrowAndResultToo() {
    List<RecipeView.Item> items = new ArrayList<>();
    for (int index = 0; index < 8; index++) {
      items.add(GuideFixture.item("minecraft:stone", 1));
    }
    GuiFrame.Page<GuideMenus.Piece> page = GuideMenus.page(page(new GuideView.Step(1, "Place", items,
        GuideFixture.item("minecraft:chest", 1)))).page(0);

    assertThat(page.rows()).isEqualTo(2);
    assertThat(at(page, 1, 1).item().kind()).isEqualTo(GuideMenus.Kind.ARROW);
    assertThat(at(page, 1, 2).item().kind()).isEqualTo(GuideMenus.Kind.RESULT);
  }

  @Test
  void aPageOfTextAloneHasAnEmptyBody() {
    GuiFrame.Layout<GuideMenus.Piece> layout = GuideMenus.page(page(new GuideView.Line("Only words.")));

    assertThat(layout.pageCount()).isEqualTo(1);
    assertThat(layout.page(0).cells()).isEmpty();
  }

  @Test
  void wrapBreaksAtSpacesWithinTheWidth() {
    assertThat(GuideMenus.wrap("Hold a Blank Animus Core, sneak and right-click the golem.", 20))
        .containsExactly("Hold a Blank Animus", "Core, sneak and", "right-click the", "golem.");
    assertThat(GuideMenus.wrap("Short", 20)).containsExactly("Short");
    assertThat(GuideMenus.wrap("Unbreakablewordhere ok", 5)).containsExactly("Unbreakablewordhere", "ok");
  }

  private static GuideView.Entry page(GuideView.Block... blocks) {
    return new GuideView.Entry("test", "Items", RecipeView.Item.NONE, "Test", "", 0, "", List.of(blocks));
  }
}

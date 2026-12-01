package art.arcane.adapt.client.view;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RecipeCellsTest {
  private static RecipeView.Item item(String id) {
    return new RecipeView.Item(IconRef.item(id), "", "", 1, List.of());
  }

  private static RecipeView view(RecipeView.Kind kind, int width, String... inputs) {
    List<RecipeView.Item> items = new ArrayList<>();
    for (String input : inputs) {
      items.add(input.isEmpty() ? RecipeView.Item.NONE : item("minecraft:" + input));
    }
    return new RecipeView("adapt:a/b", kind, 1, "g", width, items, item("minecraft:stick"));
  }

  /** The item id in each of the nine cells, "" where empty. */
  private static List<String> grid(RecipeView recipe) {
    List<String> grid = new ArrayList<>();
    for (int cell = 0; cell < RecipeCells.SIZE; cell++) {
      RecipeView.Item item = RecipeCells.at(recipe, cell);
      grid.add(item.empty() ? "" : item.icon().itemId().replace("minecraft:", ""));
    }
    return grid;
  }

  @Test
  void aShapedRecipeKeepsItsWidth() {
    RecipeView recipe = view(RecipeView.Kind.SHAPED, 2, "a", "b", "c", "d");
    assertThat(grid(recipe)).containsExactly("a", "b", "", "c", "d", "", "", "", "");
    assertThat(RecipeCells.tiles(recipe)).hasSize(9);
    assertThat(RecipeCells.station(recipe).empty()).isTrue();
  }

  @Test
  void aShapelessRecipeFillsRowByRow() {
    assertThat(grid(view(RecipeView.Kind.SHAPELESS, 0, "a", "b", "c", "d"))).containsExactly("a", "b", "c", "d", "", "", "", "", "");
  }

  @Test
  void cookingAndStonecuttingSetTheirInputInTheCentreBesideTheirStation() {
    RecipeView cooking = view(RecipeView.Kind.COOKING, 0, "beef", "campfire");
    assertThat(grid(cooking)).containsExactly("", "", "", "", "beef", "", "", "", "");
    assertThat(RecipeCells.cells(cooking)).containsExactly(RecipeCells.CENTRE, RecipeCells.STATION);
    assertThat(RecipeCells.tiles(cooking)).containsExactly(4);
    assertThat(RecipeCells.station(cooking).icon().itemId()).isEqualTo("minecraft:campfire");
    assertThat(RecipeCells.station(view(RecipeView.Kind.STONECUTTING, 0, "stone")).icon().itemId()).isEqualTo("minecraft:stonecutter");
  }

  @Test
  void smithingRunsAcrossTheMiddleRow() {
    RecipeView smithing = view(RecipeView.Kind.SMITHING, 0, "", "diamond_sword", "netherite_ingot");
    assertThat(grid(smithing)).containsExactly("", "", "", "", "diamond_sword", "netherite_ingot", "", "", "");
    assertThat(RecipeCells.tiles(smithing)).containsExactly(3, 4, 5);
    assertThat(RecipeCells.station(smithing).icon().itemId()).isEqualTo("minecraft:smithing_table");
  }

  @Test
  void brewsAndMixesSetTheIngredientOverTheBottles() {
    assertThat(grid(view(RecipeView.Kind.BREWING, 0, "potion", "sugar"))).containsExactly("", "sugar", "", "", "potion", "", "", "", "");
    RecipeView two = view(RecipeView.Kind.MIXING, 0, "potion", "potion", "glowstone_dust");
    assertThat(grid(two)).containsExactly("", "glowstone_dust", "", "potion", "", "potion", "", "", "");
    assertThat(RecipeCells.tiles(two)).containsExactlyInAnyOrder(1, 3, 5);
    assertThat(grid(view(RecipeView.Kind.MIXING, 0, "potion", "potion", "potion", "glowstone_dust")))
        .containsExactly("", "glowstone_dust", "", "potion", "potion", "potion", "", "", "");
    assertThat(RecipeCells.station(two).icon().itemId()).isEqualTo("minecraft:brewing_stand");
  }

  @Test
  void aStationRecipeSetsFourItemsInAPlusAroundItsCentreAndShowsItsStation() {
    RecipeView infusion = view(RecipeView.Kind.STATION, 0, "lodestone", "heart", "n", "e", "s", "w");
    assertThat(grid(infusion)).containsExactly("", "n", "", "w", "heart", "e", "", "s", "");
    assertThat(RecipeCells.cells(infusion)[0]).isEqualTo(RecipeCells.STATION);
    assertThat(RecipeCells.tiles(infusion)).containsExactlyInAnyOrder(1, 3, 4, 5, 7);
    assertThat(RecipeCells.station(infusion).icon().itemId()).isEqualTo("minecraft:lodestone");
  }

  @Test
  void aStationRecipeWithMoreThanFourAroundItRingsItsCentre() {
    RecipeView ring = view(RecipeView.Kind.STATION, 0, "lodestone", "c", "a", "b", "d", "e", "f");
    assertThat(grid(ring)).containsExactly("", "a", "b", "", "c", "d", "", "f", "e");
  }
}

package art.arcane.adapt.client.view;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a recipe's inputs go in a 3x3 recipe grid (cells 0 to 8, row by row), each kind in the form of what
 * makes it: crafting fills the grid, a shaped recipe keeping its width; cooking and stonecutting set their input in the
 * centre; smithing sets template, base and addition across the middle row; a brew sets its ingredient over its bottle,
 * a mix its ingredient over its bottles side by side; a station recipe sets its centre item in the centre with the
 * items around it, a plus for four or fewer, a ring for more. Every kind but crafting names its station block, drawn
 * beside the grid: the block that cooks it, the stonecutter, the smithing table, the brewing stand, or the station
 * recipe's own.
 */
public final class RecipeCells {
  public static final int SIZE = 9;
  public static final int CENTRE = 4;
  /** The cell of an input that is the station block, not a grid cell. */
  public static final int STATION = -1;
  private static final int[] PLUS = {1, 5, 7, 3};
  private static final int[] RING = {1, 2, 5, 8, 7, 6, 3, 0};

  private RecipeCells() {
  }

  /** The grid cell of each of {@code recipe}'s inputs, in input order; {@link #STATION} for its station block. */
  public static int[] cells(RecipeView recipe) {
    int inputs = recipe.inputs().size();
    int[] cells = new int[inputs];
    switch (recipe.kind()) {
      case SHAPED -> {
        int width = Math.max(1, recipe.width());
        for (int index = 0; index < inputs; index++) {
          cells[index] = ((index / width) * 3) + (index % width);
        }
      }
      case SHAPELESS -> {
        for (int index = 0; index < inputs; index++) {
          cells[index] = index;
        }
      }
      case COOKING -> {
        cells[0] = CENTRE;
        cells[1] = STATION;
      }
      case STONECUTTING -> cells[0] = CENTRE;
      case SMITHING -> {
        for (int index = 0; index < inputs; index++) {
          cells[index] = 3 + index;
        }
      }
      case BREWING -> {
        cells[0] = CENTRE;
        cells[1] = 1;
      }
      case MIXING -> {
        int bottles = inputs - 1;
        for (int index = 0; index < bottles; index++) {
          cells[index] = bottles == 2 ? 3 + (2 * index) : 3 + index;
        }
        cells[bottles] = 1;
      }
      case STATION -> {
        cells[0] = STATION;
        cells[1] = CENTRE;
        int[] around = inputs - 2 <= PLUS.length ? PLUS : RING;
        for (int index = 2; index < inputs; index++) {
          cells[index] = around[index - 2];
        }
      }
    }
    return cells;
  }

  /** The input in grid cell {@code cell}, or {@link RecipeView.Item#NONE}. */
  public static RecipeView.Item at(RecipeView recipe, int cell) {
    int[] cells = cells(recipe);
    for (int index = 0; index < cells.length; index++) {
      if (cells[index] == cell) {
        return recipe.inputs().get(index);
      }
    }
    return RecipeView.Item.NONE;
  }

  /** The grid cells that get a tile: all nine for crafting, else the cells the recipe's form uses. */
  public static List<Integer> tiles(RecipeView recipe) {
    List<Integer> tiles = new ArrayList<>(SIZE);
    if (recipe.kind() == RecipeView.Kind.SHAPED || recipe.kind() == RecipeView.Kind.SHAPELESS) {
      for (int cell = 0; cell < SIZE; cell++) {
        tiles.add(cell);
      }
      return tiles;
    }
    for (int cell : cells(recipe)) {
      if (cell != STATION) {
        tiles.add(cell);
      }
    }
    return tiles;
  }

  /** The block the recipe is made at, or {@link RecipeView.Item#NONE} for crafting. */
  public static RecipeView.Item station(RecipeView recipe) {
    return switch (recipe.kind()) {
      case SHAPED, SHAPELESS -> RecipeView.Item.NONE;
      case COOKING -> recipe.inputs().get(1);
      case STONECUTTING -> block("minecraft:stonecutter");
      case SMITHING -> block("minecraft:smithing_table");
      case BREWING, MIXING -> block("minecraft:brewing_stand");
      case STATION -> recipe.inputs().get(0);
    };
  }

  private static RecipeView.Item block(String id) {
    return new RecipeView.Item(IconRef.item(id), "", "", 1, List.of());
  }
}

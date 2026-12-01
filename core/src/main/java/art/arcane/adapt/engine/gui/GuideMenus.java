package art.arcane.adapt.engine.gui;

import art.arcane.adapt.client.view.GuideGate;
import art.arcane.adapt.client.view.GuideView;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.RecipeCells;
import art.arcane.adapt.client.view.RecipeView;
import art.arcane.adapt.util.common.inventorygui.GuiFrame;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Where a guide lands in the chest menus. The index lists each section on its own rows behind a heading in column 0.
 * A page lists its blocks top to bottom: a recipe as a 3x3 crafting grid in columns 2 to 4 with an arrow and the result
 * on its middle row (a station recipe as its centre in the middle of that grid, the items around it in a plus and the
 * station block in column 1; any other recipe as its station block in column 1, then one row of inputs), a step as its
 * number then its items, an arrow and
 * its result, a row as its label then its items. Text lines go to the page's header instead of the body. An adaptation's
 * recipe list draws each recipe the same way.
 */
public final class GuideMenus {
  public static final int GRID_COLUMN = 2;
  public static final int ARROW_COLUMN = GRID_COLUMN + 3;
  public static final int RESULT_COLUMN = ARROW_COLUMN + 1;
  public static final int STATION_COLUMN = GRID_COLUMN - 1;
  private static final int GRID = 3;

  private GuideMenus() {
  }

  public enum Kind {
    /** A crafting grid cell; its item is empty for an empty cell. */
    INGREDIENT,
    ARROW,
    RESULT,
    /** The block a station recipe is made at. */
    STATION,
    /** A step's marker: its number and its text. */
    STEP,
    /** A row's label. */
    LABEL,
    ITEM
  }

  /** What one body slot shows: {@code item} for item kinds, {@code text} and {@code number} for markers and labels. */
  public record Piece(Kind kind, RecipeView.Item item, String text, int number) {
    static Piece of(Kind kind, RecipeView.Item item) {
      return new Piece(kind, item, "", 0);
    }
  }

  /** A page as the index lists it. */
  public record Listed(GuideView.Entry entry, boolean locked) {
  }

  /** The index: its section names by group index, and its layout. */
  public record Index(List<String> sections, GuiFrame.Layout<Listed> layout) {
    public Index {
      sections = List.copyOf(sections);
    }
  }

  public static Index index(GuideView guide, PlayerView player) {
    List<String> sections = new ArrayList<>();
    List<List<Listed>> groups = new ArrayList<>();
    for (Map.Entry<String, List<GuideView.Entry>> section : GuideGate.sections(guide, player).entrySet()) {
      List<Listed> listed = new ArrayList<>();
      for (GuideView.Entry entry : section.getValue()) {
        listed.add(new Listed(entry, GuideGate.state(entry, player) == GuideGate.State.LOCKED));
      }
      sections.add(section.getKey());
      groups.add(listed);
    }
    return new Index(sections, GuiFrame.groups(groups, true));
  }

  /** The page {@code pageId} when {@code player} may read it; null for the index, a locked or hidden page, or none. */
  public static GuideView.Entry openable(GuideView guide, PlayerView player, String pageId) {
    for (GuideView.Entry entry : guide.entries()) {
      if (entry.id().equals(pageId)) {
        return GuideGate.state(entry, player) == GuideGate.State.OPEN ? entry : null;
      }
    }
    return null;
  }

  /** The page's text lines in order, for its header. */
  public static List<String> lines(GuideView.Entry entry) {
    List<String> lines = new ArrayList<>();
    for (GuideView.Block block : entry.blocks()) {
      if (block instanceof GuideView.Line line) {
        lines.add(line.text());
      }
    }
    return lines;
  }

  /** {@code text} broken at spaces into lines of at most {@code width} characters; a longer word keeps its own line. */
  public static List<String> wrap(String text, int width) {
    List<String> lines = new ArrayList<>();
    StringBuilder line = new StringBuilder();
    for (String word : text.trim().split("\\s+")) {
      if (!line.isEmpty() && line.length() + 1 + word.length() > width) {
        lines.add(line.toString());
        line.setLength(0);
      }
      if (!line.isEmpty()) {
        line.append(' ');
      }
      line.append(word);
    }
    lines.add(line.toString());
    return lines;
  }

  public static GuiFrame.Layout<Piece> page(GuideView.Entry entry) {
    List<List<List<GuiFrame.Cell<Piece>>>> blocks = new ArrayList<>();
    for (int index = 0; index < entry.blocks().size(); index++) {
      List<List<GuiFrame.Cell<Piece>>> rows = switch (entry.blocks().get(index)) {
        case GuideView.Line ignored -> List.of();
        case GuideView.Recipe recipe -> recipe(recipe.recipe(), index);
        case GuideView.Step step -> step(step, index);
        case GuideView.Row row -> row(row, index);
      };
      if (!rows.isEmpty()) {
        blocks.add(rows);
      }
    }
    return GuiFrame.blocks(blocks);
  }

  /** {@code recipes}, one block each, every cell's group the index of its recipe. */
  public static GuiFrame.Layout<Piece> recipes(List<RecipeView> recipes) {
    List<List<List<GuiFrame.Cell<Piece>>>> blocks = new ArrayList<>();
    for (int index = 0; index < recipes.size(); index++) {
      blocks.add(recipe(recipes.get(index), index));
    }
    return GuiFrame.blocks(blocks);
  }

  private static List<List<GuiFrame.Cell<Piece>>> recipe(RecipeView recipe, int block) {
    if (recipe.kind() == RecipeView.Kind.STATION) {
      return station(recipe, block);
    }
    boolean crafted = recipe.kind() == RecipeView.Kind.SHAPED || recipe.kind() == RecipeView.Kind.SHAPELESS;
    if (!crafted) {
      List<GuiFrame.Cell<Piece>> row = new ArrayList<>();
      row.add(new GuiFrame.Cell<>(0, STATION_COLUMN, block, Piece.of(Kind.STATION, RecipeCells.station(recipe))));
      int[] cells = RecipeCells.cells(recipe);
      int column = GRID_COLUMN;
      for (int index = 0; index < cells.length; index++) {
        if (cells[index] != RecipeCells.STATION) {
          row.add(new GuiFrame.Cell<>(0, column++, block, Piece.of(Kind.INGREDIENT, recipe.inputs().get(index))));
        }
      }
      row.add(new GuiFrame.Cell<>(0, column++, block, Piece.of(Kind.ARROW, RecipeView.Item.NONE)));
      row.add(new GuiFrame.Cell<>(0, column, block, Piece.of(Kind.RESULT, recipe.result())));
      return List.of(row);
    }
    int width = recipe.kind() == RecipeView.Kind.SHAPED ? Math.max(1, Math.min(GRID, recipe.width())) : GRID;
    List<List<GuiFrame.Cell<Piece>>> rows = new ArrayList<>();
    for (int row = 0; row < GRID; row++) {
      List<GuiFrame.Cell<Piece>> cells = new ArrayList<>();
      for (int column = 0; column < GRID; column++) {
        int input = row * width + column;
        RecipeView.Item item = column < width && input < recipe.inputs().size() ? recipe.inputs().get(input) : RecipeView.Item.NONE;
        cells.add(new GuiFrame.Cell<>(0, GRID_COLUMN + column, block, Piece.of(Kind.INGREDIENT, item)));
      }
      if (row == GRID / 2) {
        cells.add(new GuiFrame.Cell<>(0, ARROW_COLUMN, block, Piece.of(Kind.ARROW, RecipeView.Item.NONE)));
        cells.add(new GuiFrame.Cell<>(0, RESULT_COLUMN, block, Piece.of(Kind.RESULT, recipe.result())));
      }
      rows.add(cells);
    }
    return rows;
  }

  /** The inputs in the grid cells {@link RecipeCells} gives them, the station block left of the grid. */
  private static List<List<GuiFrame.Cell<Piece>>> station(RecipeView recipe, int block) {
    List<List<GuiFrame.Cell<Piece>>> rows = new ArrayList<>();
    for (int row = 0; row < GRID; row++) {
      rows.add(new ArrayList<>());
    }
    int middle = GRID / 2;
    int[] cells = RecipeCells.cells(recipe);
    for (int index = 0; index < cells.length; index++) {
      RecipeView.Item input = recipe.inputs().get(index);
      if (cells[index] == RecipeCells.STATION) {
        rows.get(middle).add(new GuiFrame.Cell<>(0, STATION_COLUMN, block, Piece.of(Kind.STATION, input)));
      } else {
        rows.get(cells[index] / GRID).add(new GuiFrame.Cell<>(0, GRID_COLUMN + cells[index] % GRID, block,
            Piece.of(Kind.INGREDIENT, input)));
      }
    }
    List<GuiFrame.Cell<Piece>> row = rows.get(middle);
    row.add(new GuiFrame.Cell<>(0, ARROW_COLUMN, block, Piece.of(Kind.ARROW, RecipeView.Item.NONE)));
    row.add(new GuiFrame.Cell<>(0, RESULT_COLUMN, block, Piece.of(Kind.RESULT, recipe.result())));
    for (List<GuiFrame.Cell<Piece>> line : rows) {
      line.sort(Comparator.comparingInt((GuiFrame.Cell<Piece> cell) -> cell.column()));
    }
    return rows;
  }

  private static List<List<GuiFrame.Cell<Piece>>> step(GuideView.Step step, int block) {
    List<Piece> pieces = new ArrayList<>();
    for (RecipeView.Item item : step.items()) {
      if (!item.empty()) {
        pieces.add(Piece.of(Kind.ITEM, item));
      }
    }
    if (!step.result().empty()) {
      pieces.add(Piece.of(Kind.ARROW, RecipeView.Item.NONE));
      pieces.add(Piece.of(Kind.RESULT, step.result()));
    }
    return labelled(new Piece(Kind.STEP, RecipeView.Item.NONE, step.text(), step.number()), pieces, block);
  }

  private static List<List<GuiFrame.Cell<Piece>>> row(GuideView.Row row, int block) {
    List<Piece> pieces = new ArrayList<>();
    for (RecipeView.Item item : row.items()) {
      if (!item.empty()) {
        pieces.add(Piece.of(Kind.ITEM, item));
      }
    }
    return labelled(new Piece(Kind.LABEL, RecipeView.Item.NONE, row.label(), 0), pieces, block);
  }

  /** {@code label} in column 0, then {@code pieces} from column 1, wrapping to further rows from column 1. */
  private static List<List<GuiFrame.Cell<Piece>>> labelled(Piece label, List<Piece> pieces, int block) {
    List<List<GuiFrame.Cell<Piece>>> rows = new ArrayList<>();
    List<GuiFrame.Cell<Piece>> first = new ArrayList<>();
    first.add(new GuiFrame.Cell<>(0, 0, block, label));
    rows.add(first);
    for (int index = 0; index < pieces.size(); index++) {
      if (index > 0 && index % GuiFrame.LABELLED_WIDTH == 0) {
        rows.add(new ArrayList<>());
      }
      rows.getLast().add(new GuiFrame.Cell<>(0, 1 + index % GuiFrame.LABELLED_WIDTH, block, pieces.get(index)));
    }
    return rows;
  }
}

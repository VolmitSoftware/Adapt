package art.arcane.adapt.engine.gui;

import art.arcane.adapt.client.view.GuideView;
import art.arcane.adapt.client.view.RecipeView;
import art.arcane.adapt.util.common.inventorygui.GuiFrame;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The sample guide's chest menus as slot maps under {@code art/arcane/adapt/engine/gui/golden}; set
 * ADAPT_UPDATE_GUIDE_GOLDENS=1 to rewrite them. Marks: {@code =} bar, {@code H} header, {@code B} back, {@code <} {@code P}
 * {@code >} pager, {@code L} heading or label, {@code e} page, {@code x} locked page, {@code g} empty grid cell,
 * {@code i} ingredient, {@code a} arrow, {@code r} result, {@code s} station block, {@code o} item, a digit for a step,
 * {@code .} empty. The recipe list notes a locked slot with the level that unlocks it and a slot that takes other items
 * with them.
 */
class GuideMenusGoldenTest {
  private static final Path SOURCE = Path.of("src/test/resources/art/arcane/adapt/engine/gui/golden");

  @Test
  void index() {
    GuideMenus.Index index = GuideMenus.index(GuideFixture.guide(), GuideFixture.player());
    StringBuilder out = new StringBuilder("title Guide\nH golemancy\n");
    for (int page = 0; page < index.layout().pageCount(); page++) {
      GuiFrame.Page<GuideMenus.Listed> shown = index.layout().page(page);
      char[][] grid = grid(index.layout().bodyRows());
      StringBuilder legend = new StringBuilder();
      for (GuiFrame.Cell<GuideMenus.Listed> cell : shown.cells()) {
        if (cell.heading()) {
          grid[cell.row()][cell.column()] = 'L';
          legend.append(slot(cell)).append("L ").append(index.sections().get(cell.group())).append('\n');
        } else {
          GuideView.Entry entry = cell.item().entry();
          grid[cell.row()][cell.column()] = cell.item().locked() ? 'x' : 'e';
          legend.append(slot(cell)).append(cell.item().locked() ? "x " : "e ").append(describe(entry.icon())).append(" \"")
              .append(entry.title()).append('"').append(cell.item().locked() ? " lore \"" + entry.unlock() + "\"" : "").append('\n');
        }
      }
      append(out, page, index.layout().pageCount(), grid, legend);
    }
    check("index", out.toString());
  }

  @Test
  void crook() {
    check("crook", page(GuideFixture.entry("crook")));
  }

  @Test
  void build() {
    check("build", page(GuideFixture.entry("build")));
  }

  @Test
  void blankCore() {
    check("blank-core", page(GuideFixture.entry("blank-core")));
  }

  @Test
  void recipes() {
    List<RecipeView> recipes = GuideFixture.recipes();
    GuiFrame.Layout<GuideMenus.Piece> layout = GuideMenus.recipes(recipes);
    StringBuilder out = new StringBuilder("title Recipes\nH adaptation\nviewer level " + GuideFixture.RECIPE_LEVEL + "\n");
    dump(out, layout, (GuiFrame.Cell<GuideMenus.Piece> cell) -> {
      RecipeView recipe = recipes.get(cell.group());
      RecipeGui.Note note = RecipeGui.note(cell.item(), recipe, GuideFixture.RECIPE_LEVEL);
      StringBuilder text = new StringBuilder(note.locked() ? " locked \"Unlocks at level " + recipe.requiredLevel() + "\"" : "");
      for (RecipeView.Item other : note.others()) {
        text.append(text.isEmpty() ? " or " : ", ").append(other.icon().itemId());
      }
      return text.toString();
    });
    check("recipes", out.toString());
  }

  private static String page(GuideView.Entry entry) {
    GuiFrame.Layout<GuideMenus.Piece> layout = GuideMenus.page(entry);
    StringBuilder out = new StringBuilder("title " + entry.title() + "\nH " + describe(entry.icon()) + " \"" + entry.title() + "\"\n");
    for (String line : GuideMenus.lines(entry)) {
      out.append("  lore \"").append(line).append("\"\n");
    }
    dump(out, layout, (GuiFrame.Cell<GuideMenus.Piece> cell) -> "");
    return out.toString();
  }

  /** Each page of {@code layout} as a slot map and its legend, each legend line ending with what {@code note} adds. */
  private static void dump(StringBuilder out, GuiFrame.Layout<GuideMenus.Piece> layout, Function<GuiFrame.Cell<GuideMenus.Piece>, String> note) {
    for (int page = 0; page < layout.pageCount(); page++) {
      char[][] grid = grid(layout.bodyRows());
      StringBuilder legend = new StringBuilder();
      for (GuiFrame.Cell<GuideMenus.Piece> cell : layout.page(page).cells()) {
        GuideMenus.Piece piece = cell.item();
        char mark = switch (piece.kind()) {
          case INGREDIENT -> piece.item().empty() ? 'g' : 'i';
          case ARROW -> 'a';
          case RESULT -> 'r';
          case STATION -> 's';
          case STEP -> Character.forDigit(Math.min(9, piece.number()), 10);
          case LABEL -> 'L';
          case ITEM -> 'o';
        };
        grid[cell.row()][cell.column()] = mark;
        if (mark == 'g' || mark == 'a') {
          continue;
        }
        legend.append(slot(cell)).append(mark).append(' ');
        if (piece.kind() == GuideMenus.Kind.STEP || piece.kind() == GuideMenus.Kind.LABEL) {
          legend.append('"').append(String.join("\" / \"", GuideMenus.wrap(piece.text(), 42))).append('"');
        } else {
          legend.append(describe(piece.item()));
        }
        legend.append(note.apply(cell)).append('\n');
      }
      append(out, page, layout.pageCount(), grid, legend);
    }
  }

  private static char[][] grid(int bodyRows) {
    char[][] grid = new char[bodyRows][GuiFrame.COLUMNS];
    for (char[] row : grid) {
      Arrays.fill(row, '.');
    }
    return grid;
  }

  private static void append(StringBuilder out, int page, int pages, char[][] grid, StringBuilder legend) {
    out.append("\npage ").append(page + 1).append('/').append(pages).append('\n');
    out.append("= = = = H = = = =\n");
    for (char[] row : grid) {
      for (int column = 0; column < row.length; column++) {
        out.append(column == 0 ? "" : " ").append(row[column]);
      }
      out.append('\n');
    }
    char previous = page > 0 ? '<' : '=';
    char info = pages > 1 ? 'P' : '=';
    char next = page < pages - 1 ? '>' : '=';
    out.append("B = = ").append(previous).append(' ').append(info).append(' ').append(next).append(" = = =\n");
    out.append(legend);
  }

  private static String slot(GuiFrame.Cell<?> cell) {
    return "  r" + cell.row() + "c" + cell.column() + " ";
  }

  private static String describe(RecipeView.Item item) {
    StringBuilder text = new StringBuilder(item.icon().itemId());
    if (item.icon().customModelData() > 0) {
      text.append(" look ").append(item.icon().customModelData());
    }
    if (item.count() > 1) {
      text.append(" x").append(item.count());
    }
    if (!item.name().isEmpty()) {
      text.append(" \"").append(item.name()).append('"');
    }
    return text.toString();
  }

  private static void check(String name, String actual) {
    if ("1".equals(System.getenv("ADAPT_UPDATE_GUIDE_GOLDENS"))) {
      try {
        Files.createDirectories(SOURCE);
        Files.writeString(SOURCE.resolve(name + ".txt"), actual, StandardCharsets.UTF_8);
      } catch (IOException failure) {
        throw new UncheckedIOException(failure);
      }
      return;
    }
    try (InputStream raw = GuideMenusGoldenTest.class.getResourceAsStream("golden/" + name + ".txt")) {
      assertThat(raw).as("golden " + name).isNotNull();
      assertThat(actual).isEqualTo(new String(raw.readAllBytes(), StandardCharsets.UTF_8));
    } catch (IOException failure) {
      throw new UncheckedIOException(failure);
    }
  }
}

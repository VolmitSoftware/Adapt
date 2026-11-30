package art.arcane.adapt.pack.screen;

import art.arcane.adapt.client.view.GuideView;
import art.arcane.adapt.client.view.RecipeView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * A guide page's blocks cut into parts and laid onto leaves of body rows. A body row holds two text lines or one row
 * of slots. A leaf's rows come in regions (the chest rows, then the inventory rows below the gap); slot rows that
 * belong together never cross from one region into the next, and a block starts below the gap rather than run across
 * it when the region below holds it. Each block's parts stay on one leaf when they fit one.
 */
final class GuideFlow {
  /** A step's items to a slot row, in the recipe grid's three columns. */
  static final int STEP_ITEMS = 3;
  /** A labelled row's items to a slot row, in the page's right half. */
  static final int ROW_ITEMS = 4;

  private GuideFlow() {
  }

  /** One piece of a block: a text line, or slot rows. */
  sealed interface Part {
    /** The slot rows it takes; 0 for a text line, which takes half a row. */
    int rows();
  }

  /** One wrapped text line. */
  record Line(String markup) implements Part {
    @Override
    public int rows() {
      return 0;
    }
  }

  /** A crafting grid with its arrow and result, three rows tall. */
  record Recipe(RecipeView recipe) implements Part {
    @Override
    public int rows() {
      return 3;
    }
  }

  /** A step's items in the grid's columns, with the arrow and its result when {@code result} is not empty. */
  record Items(List<RecipeView.Item> items, RecipeView.Item result) implements Part {
    @Override
    public int rows() {
      return 1;
    }
  }

  /** A row's label (empty on the rows it runs on to) and its items. */
  record Labelled(String label, List<RecipeView.Item> items) implements Part {
    @Override
    public int rows() {
      return 1;
    }
  }

  /** A part at text line {@code line} of its leaf; slot parts start on even lines. */
  record Placed(Part part, int line) {
  }

  /**
   * The parts of each block. {@code wrap} turns a text into its plain lines at the page's width; a step's number is set
   * in {@code ink} before its text.
   */
  static List<List<Part>> groups(List<GuideView.Block> blocks, int ink, Function<String, List<String>> wrap) {
    List<List<Part>> groups = new ArrayList<>();
    for (GuideView.Block block : blocks) {
      List<Part> parts = new ArrayList<>();
      switch (block) {
        case GuideView.Line line -> {
          for (String text : wrap.apply(line.text())) {
            parts.add(new Line(text));
          }
        }
        case GuideView.Recipe recipe -> parts.add(new Recipe(recipe.recipe()));
        case GuideView.Step step -> {
          String number = step.number() + ".";
          List<String> lines = wrap.apply(number + " " + step.text());
          for (int index = 0; index < lines.size(); index++) {
            String text = lines.get(index);
            boolean numbered = index == 0 && text.startsWith(number);
            parts.add(new Line(numbered ? PackLabels.coloured(ink, number) + PackLabels.coloured(PackLabels.INK, text.substring(number.length()))
                : text));
          }
          List<List<RecipeView.Item>> chunks = chunks(step.items(), STEP_ITEMS);
          for (int index = 0; index < chunks.size(); index++) {
            RecipeView.Item result = index == chunks.size() - 1 ? step.result() : RecipeView.Item.NONE;
            if (!chunks.get(index).isEmpty() || !result.empty()) {
              parts.add(new Items(chunks.get(index), result));
            }
          }
        }
        case GuideView.Row row -> {
          List<List<RecipeView.Item>> chunks = chunks(row.items(), ROW_ITEMS);
          for (int index = 0; index < chunks.size(); index++) {
            parts.add(new Labelled(index == 0 ? row.label() : "", chunks.get(index)));
          }
        }
      }
      if (!parts.isEmpty()) {
        groups.add(parts);
      }
    }
    return groups;
  }

  /** {@code items} in runs of {@code size}; one empty run for none. */
  private static List<List<RecipeView.Item>> chunks(List<RecipeView.Item> items, int size) {
    List<List<RecipeView.Item>> chunks = new ArrayList<>();
    for (int start = 0; start == 0 || start < items.size(); start += size) {
      chunks.add(items.subList(start, Math.min(items.size(), start + size)));
    }
    return chunks;
  }

  /**
   * {@code groups} on leaves of body rows in {@code regions} (the rows of each region, top first). A group that does not
   * fit what is left of a leaf starts the next; one longer than a whole leaf runs on part by part. A block that opens
   * with text after one that closed with text leaves a blank line between them when either has slots, so a step stands
   * apart from the text around it while lines of text run on. Always one leaf at least.
   */
  static List<List<Placed>> leaves(List<List<Part>> groups, List<Integer> regions) {
    List<List<Placed>> leaves = new ArrayList<>();
    List<Placed> leaf = new ArrayList<>();
    int at = 0;
    boolean afterText = false;
    boolean afterSlots = false;
    for (List<Part> group : groups) {
      boolean slots = group.stream().anyMatch((Part part) -> part.rows() > 0);
      if (afterText && at > 0 && group.get(0) instanceof Line && (slots || afterSlots)) {
        at++;
      }
      afterSlots = slots;
      if (at > 0 && !fits(group, at, regions)) {
        leaves.add(leaf);
        leaf = new ArrayList<>();
        at = 0;
      }
      afterText = group.get(group.size() - 1) instanceof Line;
      at = settle(group, at, regions);
      for (Part part : group) {
        int line = line(part, at, regions);
        if (line < 0 && at > 0) {
          leaves.add(leaf);
          leaf = new ArrayList<>();
          at = 0;
          line = line(part, at, regions);
        }
        if (line < 0) {
          continue;
        }
        leaf.add(new Placed(part, line));
        at = end(part, line);
      }
    }
    leaves.add(leaf);
    return leaves;
  }

  /**
   * Where {@code group} starts from line {@code at}: there, or at the start of the next region when from {@code at} it
   * would run across the gap and the next region holds all of it.
   */
  private static int settle(List<Part> group, int at, List<Integer> regions) {
    int end = 0;
    for (int index = 0; index < regions.size() - 1; index++) {
      end += 2 * regions.get(index);
      if (at < end) {
        boolean crosses = fits(group, at, regions) && last(group, at, regions) >= end;
        int next = end + (2 * regions.get(index + 1));
        return crosses && fits(group, end, regions) && last(group, end, regions) < next ? end : at;
      }
    }
    return at;
  }

  /** The last line {@code group} takes when it is laid from line {@code at}. */
  private static int last(List<Part> group, int at, List<Integer> regions) {
    int cursor = at;
    for (Part part : group) {
      cursor = end(part, line(part, cursor, regions));
    }
    return cursor - 1;
  }

  private static boolean fits(List<Part> group, int at, List<Integer> regions) {
    int cursor = at;
    for (Part part : group) {
      int line = line(part, cursor, regions);
      if (line < 0) {
        return false;
      }
      cursor = end(part, line);
    }
    return true;
  }

  private static int end(Part part, int line) {
    return line + Math.max(1, 2 * part.rows());
  }

  /**
   * The line {@code part} takes from line {@code at} on: a text line right there, slot rows from the next row start whose
   * region holds them all; -1 when the leaf has no room.
   */
  static int line(Part part, int at, List<Integer> regions) {
    int start = 0;
    for (int region : regions) {
      int end = start + (2 * region);
      if (part.rows() == 0) {
        if (at < end) {
          return at;
        }
      } else {
        int line = Math.max(at + (at % 2), start);
        if (line + (2 * part.rows()) <= end) {
          return line;
        }
      }
      start = end;
    }
    return -1;
  }
}

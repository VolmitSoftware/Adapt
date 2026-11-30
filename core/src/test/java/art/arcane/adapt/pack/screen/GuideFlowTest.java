package art.arcane.adapt.pack.screen;

import art.arcane.adapt.client.view.GuideView;
import art.arcane.adapt.client.view.IconRef;
import art.arcane.adapt.client.view.RecipeView;
import art.arcane.adapt.pack.PackSamples;
import art.arcane.adapt.pack.layout.PackGrid;
import art.arcane.adapt.pack.layout.PackLayoutReader;
import art.arcane.adapt.pack.layout.ScreenLayout;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GuideFlowTest {
  private static final List<Integer> FULL = List.of(5, 3);
  private static final RecipeView.Item IRON = new RecipeView.Item(IconRef.item("minecraft:iron_block"), "", "", 4, List.of());
  private static final RecipeView.Item EGG = new RecipeView.Item(IconRef.item("minecraft:iron_golem_spawn_egg"), "", "", 1, List.of());
  private static final RecipeView RECIPE = new RecipeView("adapt:x/y", RecipeView.Kind.SHAPELESS, 1, "", 0, List.of(IRON), EGG);

  private static List<GuideFlow.Part> lines(int count) {
    List<GuideFlow.Part> parts = new ArrayList<>();
    for (int line = 0; line < count; line++) {
      parts.add(new GuideFlow.Line("line " + line));
    }
    return parts;
  }

  private static List<Integer> placedLines(List<GuideFlow.Placed> leaf) {
    return leaf.stream().map(GuideFlow.Placed::line).toList();
  }

  @Test
  void textRunsOnLineByLineAndSlotRowsStartOnARow() {
    List<List<GuideFlow.Placed>> leaves = GuideFlow.leaves(List.of(lines(3), List.of(new GuideFlow.Items(List.of(IRON), EGG)), lines(1)), FULL);

    assertThat(leaves).hasSize(1);
    assertThat(placedLines(leaves.get(0))).containsExactly(0, 1, 2, 4, 6);
  }

  @Test
  void aRecipeNeverCrossesTheGapBetweenTheChestAndInventoryRows() {
    List<List<GuideFlow.Placed>> leaves = GuideFlow.leaves(List.of(lines(7), List.of(new GuideFlow.Recipe(RECIPE))), FULL);

    assertThat(leaves).hasSize(1);
    assertThat(placedLines(leaves.get(0))).endsWith(10);
  }

  @Test
  void aStepStandsApartFromTextBeforeItWhileLinesOfTextRunOn() {
    List<GuideFlow.Part> step = new ArrayList<>(lines(1));
    step.add(new GuideFlow.Items(List.of(IRON), EGG));
    List<List<GuideFlow.Placed>> leaves = GuideFlow.leaves(List.of(lines(2), lines(1), step, lines(1), lines(1)), FULL);

    assertThat(placedLines(leaves.get(0))).containsExactly(0, 1, 2, 4, 6, 8, 9);
  }

  @Test
  void aBlockThatWouldRunAcrossTheGapStartsBelowItWhenItFitsThere() {
    List<List<GuideFlow.Placed>> leaves = GuideFlow.leaves(List.of(lines(7), lines(4)), FULL);

    assertThat(leaves).hasSize(1);
    assertThat(placedLines(leaves.get(0))).containsExactly(0, 1, 2, 3, 4, 5, 6, 10, 11, 12, 13);
  }

  @Test
  void aBlockThatDoesNotFitWhatIsLeftStartsTheNextLeaf() {
    List<List<GuideFlow.Placed>> leaves = GuideFlow.leaves(List.of(lines(12), List.of(new GuideFlow.Recipe(RECIPE)), lines(2)), FULL);

    assertThat(leaves).hasSize(2);
    assertThat(placedLines(leaves.get(1))).containsExactly(0, 6, 7);
    assertThat(leaves.get(1).get(0).part()).isInstanceOf(GuideFlow.Recipe.class);
  }

  @Test
  void aBlockLongerThanALeafRunsOnPartByPart() {
    List<List<GuideFlow.Placed>> leaves = GuideFlow.leaves(List.of(lines(2), lines(20)), List.of(4));

    assertThat(leaves.stream().map(List::size).toList()).containsExactly(2, 8, 8, 4);
  }

  /**
   * A page as long as Golemancy's rune pages: three infusion steps of three items and a result, six effect lines and a
   * Fits row of four, on the full page and on the top rows only. Every part lands once, in order, on lines of its own,
   * and no run of slot rows crosses the gap.
   */
  @Test
  void aLongRunePageSplitsCleanlyOverLeaves() {
    List<GuideView.Block> blocks = new ArrayList<>();
    for (int step = 1; step <= 3; step++) {
      blocks.add(new GuideView.Step(step, "Infuse the rune with these.", List.of(IRON, IRON, IRON), EGG));
    }
    for (int effect = 0; effect < 6; effect++) {
      blocks.add(new GuideView.Line("effect " + effect));
    }
    blocks.add(new GuideView.Row("Fits", Collections.nCopies(4, EGG)));
    List<List<GuideFlow.Part>> groups = GuideFlow.groups(blocks, 0, (String text) -> List.of(text.split(" (?=with)")));
    List<GuideFlow.Part> parts = groups.stream().flatMap(List::stream).toList();
    for (List<Integer> regions : List.of(FULL, List.of(4))) {
      List<List<GuideFlow.Placed>> leaves = GuideFlow.leaves(groups, regions);
      List<GuideFlow.Part> placed = new ArrayList<>();
      for (List<GuideFlow.Placed> leaf : leaves) {
        List<Integer> taken = new ArrayList<>();
        for (GuideFlow.Placed part : leaf) {
          placed.add(part.part());
          int lines = Math.max(1, 2 * part.part().rows());
          for (int line = part.line(); line < part.line() + lines; line++) {
            assertThat(taken).as("line " + line + " of " + regions).doesNotContain(line);
            taken.add(line);
          }
          int boundary = 2 * regions.get(0);
          if (part.part().rows() > 0) {
            assertThat(part.line() < boundary && part.line() + lines > boundary).as("across the gap").isFalse();
          }
        }
        assertThat(taken).allMatch((Integer line) -> line < 2 * regions.stream().mapToInt(Integer::intValue).sum());
      }
      assertThat(placed).as(regions.toString()).isEqualTo(parts);
    }
  }

  @Test
  void anEmptyPageIsOneEmptyLeaf() {
    assertThat(GuideFlow.leaves(List.of(), FULL)).containsExactly(List.of());
  }

  @Test
  void aStepIsItsNumberedTextThenItsItemsInRowsOfThreeWithTheResultOnTheLast() {
    List<RecipeView.Item> four = Collections.nCopies(4, IRON);
    List<List<GuideFlow.Part>> groups = GuideFlow.groups(List.of(new GuideView.Step(2, "Stand iron in a T.", four, EGG)), 0xAA0000,
        (String text) -> List.of(text));

    assertThat(groups).hasSize(1);
    List<GuideFlow.Part> parts = groups.get(0);
    assertThat(parts).hasSize(3);
    assertThat(((GuideFlow.Line) parts.get(0)).markup()).startsWith(PackLabels.coloured(0xAA0000, "2.")).endsWith(" Stand iron in a T.");
    assertThat(parts.get(1)).isEqualTo(new GuideFlow.Items(four.subList(0, 3), RecipeView.Item.NONE));
    assertThat(parts.get(2)).isEqualTo(new GuideFlow.Items(four.subList(3, 4), EGG));
  }

  @Test
  void aStepWithNoItemsAndNoResultIsOnlyItsText() {
    List<List<GuideFlow.Part>> groups = GuideFlow.groups(List.of(new GuideView.Step(1, "Wait.", List.of(), RecipeView.Item.NONE)), 0,
        (String text) -> List.of(text));

    assertThat(groups.get(0)).hasSize(1).allMatch((GuideFlow.Part part) -> part instanceof GuideFlow.Line);
  }

  @Test
  void aRowKeepsItsLabelOnItsFirstRowOfFourItems() {
    List<RecipeView.Item> five = Collections.nCopies(5, IRON);
    List<List<GuideFlow.Part>> groups = GuideFlow.groups(List.of(new GuideView.Row("Fits", five)), 0, (String text) -> List.of(text));

    assertThat(groups.get(0)).containsExactly(new GuideFlow.Labelled("Fits", five.subList(0, 4)), new GuideFlow.Labelled("", five.subList(4, 5)));
  }

  @Test
  void aLineAndARecipeAreTheirWrappedLinesAndOneGrid() {
    List<List<GuideFlow.Part>> groups = GuideFlow.groups(List.of(new GuideView.Line("a b"), new GuideView.Recipe(RECIPE)), 0,
        (String text) -> List.of(text.split(" ")));

    assertThat(groups).containsExactly(List.of(new GuideFlow.Line("a"), new GuideFlow.Line("b")), List.of(new GuideFlow.Recipe(RECIPE)));
  }

  @Test
  void theBodyRowsSplitAtTheGapOverThePlayerSlotsAndStayOneRunOnTheTopRows() {
    PackGrid grid = PackLayoutReader.builtIn().grid();
    ScreenLayout full = PackSamples.resources().layout().screen(PackGuideScreen.SCREEN, true);
    ScreenLayout top = PackSamples.resources().layout().screen(PackGuideScreen.SCREEN, false);

    assertThat(PackGuideScreen.regions(grid, full.slots(PackGuideScreen.ROWS))).containsExactly(5, 3);
    assertThat(PackGuideScreen.regions(grid, top.slots(PackGuideScreen.ROWS))).containsExactly(4);
  }
}

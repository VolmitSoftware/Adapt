package art.arcane.adapt.client.view;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RecipeCycleTest {
  private static final int CYCLE = RecipeView.Item.CYCLE_TICKS;

  private static RecipeView.Item item(String id) {
    return new RecipeView.Item(IconRef.item(id), "", "", 1, List.of());
  }

  private static RecipeView.Item any(String... ids) {
    List<RecipeView.Item> alternatives = new ArrayList<>();
    for (int index = 1; index < ids.length; index++) {
      alternatives.add(item(ids[index]));
    }
    return new RecipeView.Item(IconRef.item(ids[0]), "", "", 1, List.of(), alternatives);
  }

  private static RecipeView shapeless(RecipeView.Item result, RecipeView.Item... inputs) {
    return new RecipeView("adapt:a/b", RecipeView.Kind.SHAPELESS, 1, "g", 0, List.of(inputs), result);
  }

  private static List<String> ids(List<RecipeCycle.Frame> frames) {
    return frames.stream().map((RecipeCycle.Frame frame) -> frame.item().icon().itemId()).toList();
  }

  @Test
  void aRecipeStaysForItsSlotWithTheMostChoices() {
    assertThat(RecipeCycle.turns(shapeless(item("minecraft:stick"), item("minecraft:dirt")))).isEqualTo(1);
    assertThat(RecipeCycle.turns(shapeless(item("minecraft:stick"), any("minecraft:a", "minecraft:b"),
        any("minecraft:c", "minecraft:d", "minecraft:e")))).isEqualTo(3);
  }

  @Test
  void turnsAreBounded() {
    String[] many = new String[60];
    for (int index = 0; index < many.length; index++) {
      many[index] = "minecraft:item_" + index;
    }
    RecipeView recipe = shapeless(item("minecraft:stick"), any(many));
    assertThat(RecipeCycle.turns(recipe)).isEqualTo(RecipeCycle.MOST_TURNS);
    assertThat(RecipeCycle.frames(List.of(recipe, recipe), (RecipeView view) -> view.inputs().get(0)))
        .hasSize(2 * RecipeCycle.MOST_TURNS);
  }

  @Test
  void aLoneRecipeNeverTurnsAndEachSlotShowsItsOwnChoices() {
    RecipeView recipe = shapeless(item("minecraft:stick"), any("minecraft:a", "minecraft:b"), any("minecraft:c", "minecraft:d", "minecraft:e"));
    assertThat(RecipeCycle.at(List.of(recipe), 12345L)).isEqualTo(new RecipeCycle.Turn(0, 12345L));
    assertThat(ids(RecipeCycle.frames(List.of(recipe), (RecipeView view) -> view.inputs().get(0)))).containsExactly("minecraft:a", "minecraft:b");
    assertThat(ids(RecipeCycle.frames(List.of(recipe), (RecipeView view) -> view.inputs().get(1))))
        .containsExactly("minecraft:c", "minecraft:d", "minecraft:e");
    assertThat(ids(RecipeCycle.frames(List.of(recipe), RecipeView::result))).containsExactly("minecraft:stick");
  }

  @Test
  void aGroupShowsEachRecipeLongEnoughForEveryChoice() {
    RecipeView plain = shapeless(item("minecraft:stick"), item("minecraft:dirt"));
    RecipeView choosy = shapeless(item("minecraft:torch"), any("minecraft:a", "minecraft:b", "minecraft:c"), item("minecraft:coal"));
    List<RecipeView> group = List.of(plain, choosy);

    assertThat(RecipeCycle.at(group, 0)).isEqualTo(new RecipeCycle.Turn(0, 0));
    assertThat(RecipeCycle.at(group, CYCLE - 1)).isEqualTo(new RecipeCycle.Turn(0, CYCLE - 1));
    assertThat(RecipeCycle.at(group, CYCLE)).isEqualTo(new RecipeCycle.Turn(1, 0));
    assertThat(RecipeCycle.at(group, 3L * CYCLE + 5)).isEqualTo(new RecipeCycle.Turn(1, 2L * CYCLE + 5));
    assertThat(RecipeCycle.at(group, 4L * CYCLE)).isEqualTo(new RecipeCycle.Turn(0, 0));

    assertThat(ids(RecipeCycle.frames(group, (RecipeView view) -> view.inputs().get(0))))
        .containsExactly("minecraft:dirt", "minecraft:a", "minecraft:b", "minecraft:c");
    assertThat(ids(RecipeCycle.frames(group, (RecipeView view) -> view.inputs().size() > 1 ? view.inputs().get(1) : RecipeView.Item.NONE)))
        .containsExactly("minecraft:air", "minecraft:coal", "minecraft:coal", "minecraft:coal");
    assertThat(ids(RecipeCycle.frames(group, RecipeView::result)))
        .containsExactly("minecraft:stick", "minecraft:torch", "minecraft:torch", "minecraft:torch");
  }

  @Test
  void theFramesMatchWhatTheTurnShows() {
    RecipeView first = shapeless(item("minecraft:stick"), any("minecraft:a", "minecraft:b"));
    RecipeView second = shapeless(item("minecraft:torch"), any("minecraft:c", "minecraft:d", "minecraft:e"));
    List<RecipeView> group = List.of(first, second);
    List<RecipeCycle.Frame> frames = RecipeCycle.frames(group, (RecipeView view) -> view.inputs().get(0));
    for (long tick = 0; tick < 3L * frames.size() * CYCLE; tick += 7) {
      RecipeCycle.Turn turn = RecipeCycle.at(group, tick);
      RecipeView.Item shown = group.get(turn.member()).inputs().get(0).shown(turn.ticks());
      assertThat(shown.icon().itemId()).as("tick " + tick).isEqualTo(frames.get((int) (tick / CYCLE % frames.size())).item().icon().itemId());
      assertThat(group.get(turn.member())).isSameAs(frames.get((int) (tick / CYCLE % frames.size())).recipe());
    }
  }
}

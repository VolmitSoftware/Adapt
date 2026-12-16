package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.item.GolemItemGuard;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.engine.item.AdaptItems;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Golemancy, first ability: Bench Runes crafts tier 1 runes at a table. */
class BenchRunesTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillGolemancy.class, "golemancy");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void everyTierOneRuneGetsATableRecipe() {
    craft.ability(AbilitySlot.FIRST, 1, BenchRunes.class);

    long recipes = craft.bench.platform.recipes().registered().stream()
        .filter((Id key) -> key.path().startsWith(BenchRunes.RECIPE_PREFIX)).count();

    assertThat(recipes).isEqualTo(7);
  }

  @Test
  void aRuneCostsPartOfTheRitualsLevels() {
    craft.ability(AbilitySlot.FIRST, 3, BenchRunes.class);
    craft.bench.player.setLevel(30);

    assertThat(runeCraft().isCancelled()).isFalse();
    assertThat(craft.bench.player.level()).isEqualTo(29);
  }

  @Test
  void theGolemItemGuardsLetTheBlankRuneIntoABenchRune() {
    craft.ability(AbilitySlot.FIRST, 3, BenchRunes.class);
    Id key = runeRecipe();

    assertThat(new GolemItemGuard(GolemItems.recipeBook()).blocksRecipe(key, List.of(GolemItems.blankRune()))).isFalse();
    assertThat(AdaptItems.refusedBy(key, List.of(GolemItems.blankRune()))).isFalse();
  }

  @Test
  void tooFewLevelsRefuseTheRune() {
    craft.ability(AbilitySlot.FIRST, 1, BenchRunes.class);
    craft.bench.player.setLevel(0);

    assertThat(runeCraft().isCancelled()).isTrue();
    assertThat(craft.bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).containsPattern("Needs \\d+ levels"));
  }

  @Test
  void aCancelledRuneRestoresItsLevelCost() {
    craft.ability(AbilitySlot.FIRST, 3, BenchRunes.class);
    craft.bench.player.setLevel(30);

    runeCraft().setCancelled(true);
    craft.bench.advance(1);

    assertThat(craft.bench.player.level()).isEqualTo(30);
  }

  @Test
  void aNonRuneCraftIsLeftAlone() {
    craft.ability(AbilitySlot.FIRST, 3, BenchRunes.class);

    assertThat(craft.craft(CraftingBench.item("chest"), Id.minecraft("chest")).isCancelled()).isFalse();
  }

  private CraftItemEvent runeCraft() {
    return craft.craft(CraftingBench.item("paper"), runeRecipe(), GolemItems.blankRune());
  }

  private Id runeRecipe() {
    return craft.bench.platform.recipes().registered().stream()
        .filter((Id recipe) -> recipe.path().startsWith(BenchRunes.RECIPE_PREFIX)).findFirst().orElseThrow();
  }
}

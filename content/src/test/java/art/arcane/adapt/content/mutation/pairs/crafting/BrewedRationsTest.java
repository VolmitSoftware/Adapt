package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Brewing, first ability: Brewed Rations turns a food and a potion into effect portions. */
class BrewedRationsTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillBrewing.class, "brewing");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void breadAndASwiftnessPotionMakeTwoHalfLengthPortions() {
    craft.ability(AbilitySlot.FIRST, 1, BrewedRations.class);

    ItemRef rations = ration();
    craft.bench.adapt.post(new PlayerItemConsumeEvent(craft.bench.player, rations, Hand.MAIN_HAND, FakeItem.empty()));

    assertThat(rations.amount()).isEqualTo(2);
    assertThat(craft.bench.player.effect(Id.minecraft("speed")).durationTicks()).isEqualTo(1800);
  }

  @Test
  void theTopLevelMakesFourFullLengthPortions() {
    craft.ability(AbilitySlot.FIRST, 3, BrewedRations.class);

    assertThat(ration().amount()).isEqualTo(4);
  }

  @Test
  void eachFoodCraftsFromTwoMatchedIngredientsAsPotionSpliceDoes() {
    craft.ability(AbilitySlot.FIRST, 1, BrewedRations.class);

    RecipeSpec.Shapeless recipe = (RecipeSpec.Shapeless) craft.bench.platform.recipes().spec(BrewedRations.recipe("bread"));

    assertThat(recipe.ingredients()).allMatch((Ingredient ingredient) -> ingredient instanceof Ingredient.Matching);
    assertThat(((Ingredient.Matching) recipe.ingredients().get(0)).matches().test(CraftingBench.item("bread"))).isTrue();
    assertThat(((Ingredient.Matching) recipe.ingredients().get(1)).matches().test(Potions.of("speed", 3600))).isTrue();
    assertThat(craft.bench.platform.recipes().registered().stream()
        .filter((Id key) -> key.path().startsWith(BrewedRations.RECIPE_PREFIX)).count()).isEqualTo(BrewedRations.FOODS.size());
  }

  @Test
  void withoutTheAbilityTheGridShowsNothing() {
    craft.mutateOnly();

    assertThat(ration().isEmpty()).isTrue();
  }

  private ItemRef ration() {
    return craft.prepare(CraftingBench.item("bread"), BrewedRations.recipe("bread"), CraftingBench.item("bread"),
        Potions.of("speed", 3600)).result();
  }
}

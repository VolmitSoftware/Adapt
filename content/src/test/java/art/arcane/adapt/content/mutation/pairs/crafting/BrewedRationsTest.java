package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.platform.entity.EffectCategory;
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
import java.util.List;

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
  void eachFoodCraftsFromPlainTypesThatLeaveLacedSteelNoPredicateCountsToClaimTheGrid() {
    craft.ability(AbilitySlot.FIRST, 1, BrewedRations.class);

    for (String food : BrewedRations.FOODS) {
      RecipeSpec.Shapeless recipe = (RecipeSpec.Shapeless) craft.bench.platform.recipes().spec(BrewedRations.recipe(food));
      assertThat(recipe.ingredients()).containsExactly(Ingredient.of(Id.minecraft(food)), Ingredient.of(Id.minecraft("potion")));
    }
    assertThat(craft.bench.platform.recipes().registered().stream()
        .filter((Id key) -> key.path().startsWith(BrewedRations.RECIPE_PREFIX)).count()).isEqualTo(BrewedRations.FOODS.size());
  }

  @Test
  void noBrewingPairRecipeMatchesAPotionByPredicate() {
    craft.mutateOnly();
    Id potion = Id.minecraft("potion");

    for (Id key : List.of(LacedSteel.RECIPE, SteepedLining.RECIPE)) {
      RecipeSpec.Shapeless recipe = (RecipeSpec.Shapeless) craft.bench.platform.recipes().spec(key);
      assertThat(recipe.ingredients()).noneMatch((Ingredient ingredient) -> ingredient instanceof Ingredient.Matching);
    }
    RecipeSpec.Shapeless steeped = (RecipeSpec.Shapeless) craft.bench.platform.recipes().spec(SteepedLining.RECIPE);
    assertThat(steeped.ingredients()).contains(Ingredient.of(potion));
  }

  @Test
  void withoutTheAbilityTheGridShowsNothing() {
    craft.mutateOnly();

    assertThat(ration().isEmpty()).isTrue();
  }

  @Test
  void rationsOfAnInstantEffectStackToSixteenAndDurationRationsToSixtyFour() {
    craft.bench.platform.host().effect(Id.minecraft("instant_health"), EffectCategory.BENEFICIAL, true);
    craft.bench.platform.host().effect(Id.minecraft("speed"), EffectCategory.BENEFICIAL, false);
    craft.ability(AbilitySlot.FIRST, 3, BrewedRations.class);

    ItemRef heals = craft.prepare(CraftingBench.item("bread"), BrewedRations.recipe("bread"), CraftingBench.item("bread"),
        Potions.of("instant_health", 1)).result();
    ItemRef swift = ration();

    assertThat(heals.maxStackSize()).isEqualTo(16);
    assertThat(swift.maxStackSize()).isEqualTo(64);
  }

  @Test
  void aHealingRationHealsWhenEaten() {
    craft.bench.platform.host().effect(Id.minecraft("instant_health"), EffectCategory.BENEFICIAL, true);
    craft.ability(AbilitySlot.FIRST, 1, BrewedRations.class);
    ItemRef heals = craft.prepare(CraftingBench.item("bread"), BrewedRations.recipe("bread"), CraftingBench.item("bread"),
        Potions.of("instant_health", 1)).result();
    craft.bench.player.setHealth(10D);

    craft.bench.adapt.post(new PlayerItemConsumeEvent(craft.bench.player, heals, Hand.MAIN_HAND, FakeItem.empty()));

    assertThat(craft.bench.player.health()).isEqualTo(14D);
  }

  @Test
  void aRationGivesNothingToSomeoneWithoutTheMutation() {
    craft.ability(AbilitySlot.FIRST, 1, BrewedRations.class);
    ItemRef rations = ration();
    craft.bench.kit.learn("crafting", "brewing", AbilitySlot.FIRST, 0);

    craft.bench.adapt.post(new PlayerItemConsumeEvent(craft.bench.player, rations, Hand.MAIN_HAND, FakeItem.empty()));

    assertThat(craft.bench.player.effect(Id.minecraft("speed"))).isNull();
  }

  @Test
  void craftingARationPlaysItsOwnCue() {
    craft.ability(AbilitySlot.FIRST, 1, BrewedRations.class);
    List<AdaptEffectEvent> cues = craft.cues(CraftingPairCues.BREWED_RATIONS);

    craft.craft(CraftingBench.item("bread"), BrewedRations.recipe("bread"), CraftingBench.item("bread"), Potions.of("speed", 3600));

    assertThat(cues).hasSize(1);
  }

  private ItemRef ration() {
    return craft.prepare(CraftingBench.item("bread"), BrewedRations.recipe("bread"), CraftingBench.item("bread"),
        Potions.of("speed", 3600)).result();
  }
}

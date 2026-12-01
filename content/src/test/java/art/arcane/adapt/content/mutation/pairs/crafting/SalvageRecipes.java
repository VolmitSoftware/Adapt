package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.TestPlatform;

import java.util.List;
import java.util.Map;

/** Server recipes the take apart tests break items back into. */
final class SalvageRecipes {
  private SalvageRecipes() {
  }

  /** A boat from five oak planks and an iron block from nine ingots. */
  static void add(TestPlatform platform) {
    platform.recipes()
        .serverRecipe(new EngineRecipeView(Id.minecraft("oak_boat"), RecipeView.Kind.SHAPED, List.of("P P", "PPP"),
            Map.of('P', RecipeChoice.ofTypes(List.of(Id.minecraft("oak_planks")))), List.of(), FakeItem.of("oak_boat")))
        .serverRecipe(new EngineRecipeView(Id.minecraft("iron_block"), RecipeView.Kind.SHAPED, List.of("III", "III", "III"),
            Map.of('I', RecipeChoice.ofTypes(List.of(Id.minecraft("iron_ingot")))), List.of(), FakeItem.of("iron_block")));
  }

  /** An iron chestplate from eight ingots. */
  static void addChestplate(TestPlatform platform) {
    platform.recipes().serverRecipe(new EngineRecipeView(Id.minecraft("iron_chestplate"), RecipeView.Kind.SHAPED,
        List.of("I I", "III", "III"), Map.of('I', RecipeChoice.ofTypes(List.of(Id.minecraft("iron_ingot")))), List.of(),
        FakeItem.of("iron_chestplate")));
  }

  /**
   * A repair like Ossuary Repair's: any armor piece and a bone, shown as an iron chestplate, with the chestplate not the
   * first armor type its slot lists.
   */
  static void addAnyArmorRepair(TestPlatform platform) {
    RecipeChoice armor = RecipeChoice.ofTypes(List.of(Id.minecraft("chainmail_boots"), Id.minecraft("iron_chestplate")));
    platform.recipes().serverRecipe(new EngineRecipeView(Id.adapt("any-armor-repair"), RecipeView.Kind.SHAPELESS, List.of(),
        Map.of(), List.of(armor, RecipeChoice.ofTypes(List.of(Id.minecraft("bone")))), FakeItem.of("iron_chestplate")));
  }

  /** A shapeless recipe that takes {@code item} and a bone and gives {@code item} back, as a repair or a crate does. */
  static void addPackedAround(TestPlatform platform, String item) {
    platform.recipes().serverRecipe(new EngineRecipeView(Id.adapt("packed-" + item), RecipeView.Kind.SHAPELESS, List.of(),
        Map.of(), List.of(RecipeChoice.ofTypes(List.of(Id.minecraft(item))), RecipeChoice.ofTypes(List.of(Id.minecraft("bone")))),
        FakeItem.of(item)));
  }
}

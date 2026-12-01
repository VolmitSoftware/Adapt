package art.arcane.adapt.client.view;

import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.engine.mutation.MutatedSkill;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Pair ability recipes land on pages their mutated skills' catalogs list, so those adaptation pages draw them. */
class PairRecipePagesTest {
  @TempDir
  Path data;

  @Test
  void everyPairAbilityRecipeSitsOnAnAdaptationOfItsMutatedSkill() {
    TestPlatform platform = TestPlatform.builder(data).build();
    try (TestAdapt adapt = TestAdapt.start(platform, new BuiltinAddon())) {
      AdaptPlayer player = adapt.join(platform.player("Pair", 0.5D, 64D, 0.5D));
      SkillPair pair = new MutationKit(adapt, player).mutate("crafting", "enchanting");
      SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
      UUID viewer = UUID.randomUUID();
      List<SkillPair> built = new ArrayList<>();
      for (MutatedSkill mutated : registry.getBuiltMutatedSkills()) {
        built.add(mutated.getPair());
      }
      assertThat(built).contains(pair);
      Set<String> pages = new HashSet<>();
      for (SkillView skill : CatalogViews.build(registry, viewer, built, false).skills()) {
        for (AdaptationView adaptation : skill.adaptations()) {
          pages.add(adaptation.id());
        }
      }
      List<RecipeView> pairRecipes = RecipeViews.build(registry, viewer).stream()
          .filter((RecipeView recipe) -> recipe.adaptationId().startsWith("adapt:mutated/")).toList();

      assertThat(pairRecipes).as("the reforge smithing recipe").anyMatch((RecipeView recipe) -> recipe.kind() == RecipeView.Kind.SMITHING);
      assertThat(pairRecipes).allSatisfy((RecipeView recipe) -> assertThat(pages).as(recipe.adaptationId()).contains(recipe.adaptationId()));
    }
  }
}

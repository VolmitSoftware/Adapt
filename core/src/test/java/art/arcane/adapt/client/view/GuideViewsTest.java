package art.arcane.adapt.client.view;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.GuideBlock;
import art.arcane.adapt.api.content.GuidePage;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.item.StationRecipe;
import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The built-in Golemancy guide as a viewer receives it: every page resolves its text, recipe and unlock, item pages draw
 * Golemancy items in their own look, and the closing page lists every unlock the other pages name.
 */
class GuideViewsTest {
  private static final String GOLEMANCY = "adapt:golemancy";

  @TempDir
  static Path data;

  private static TestAdapt adapt;
  private static SkillRegistry registry;
  private static GuideView guide;

  @BeforeAll
  static void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.start(platform, new BuiltinAddon());
    registry = adapt.core().getAdaptServer().getSkillRegistry();
    adapt.awaitTicks(registry::isRecipeRegistrationReady, 10_000L);
    List<GuideView> guides = GuideViews.build(registry, UUID.randomUUID());
    guide = guides.stream().filter((GuideView view) -> view.skillId().equals(GOLEMANCY)).findFirst().orElseThrow();
  }

  @AfterAll
  static void stop() {
    adapt.close();
  }

  @Test
  void onlySkillsThatDeclareAGuideHaveOne() {
    assertThat(GuideViews.build(registry, UUID.randomUUID())).extracting(GuideView::skillId).containsExactly(GOLEMANCY);
  }

  @Test
  void everyPageHasResolvedWordsAndAUniqueId() {
    Set<String> ids = new HashSet<>();
    for (GuideView.Entry entry : guide.entries()) {
      assertThat(ids.add(entry.id())).as("duplicate page %s", entry.id()).isTrue();
      assertThat(entry.title()).as(entry.id()).isNotBlank().doesNotContain("adapt.golemancy");
      assertThat(entry.section()).as(entry.id()).isNotBlank().doesNotContain("adapt.golemancy");
      assertThat(entry.blocks()).as(entry.id()).isNotEmpty();
      for (GuideView.Block block : entry.blocks()) {
        String words = switch (block) {
          case GuideView.Line line -> line.text();
          case GuideView.Step step -> step.text();
          case GuideView.Row row -> row.label();
          case GuideView.Recipe recipe -> "recipe";
        };
        assertThat(words).as(entry.id()).isNotBlank().doesNotContain("adapt.golemancy").doesNotContain("{");
      }
    }
  }

  @Test
  void everyGatedPageNamesAnAdaptationOfTheSkillAndALevelItReaches() {
    Skill<?> skill = registry.getSkill(GOLEMANCY);
    List<String> owned = new ArrayList<>();
    for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(skill)) {
      owned.add(adaptation.getId().toString());
    }
    for (GuideView.Entry entry : guide.entries()) {
      if (entry.gated()) {
        assertThat(owned).as(entry.id()).contains(entry.adaptationId());
        Adaptation<?> adaptation = registry.getAdaptation(art.arcane.adapt.platform.value.Id.parse(entry.adaptationId()));
        assertThat(entry.level()).as(entry.id()).isBetween(1, adaptation.getMaxLevel());
        assertThat(entry.unlock()).as(entry.id()).isNotBlank();
      }
    }
  }

  /** Walkthrough pages that draw a recipe inline instead of being an item's page. */
  private static final Set<String> WALKTHROUGH_PAGES = Set.of("bind", "role", "nodes", "runes");

  @Test
  void everyRecipeTheSkillListsIsDrawnOnceOnAnItemPageInItsLook() {
    Skill<?> skill = registry.getSkill(GOLEMANCY);
    Set<String> registered = new HashSet<>();
    for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(skill)) {
      if (adaptation.isEnabled()) {
        adaptation.getRecipes().forEach((art.arcane.adapt.platform.recipe.RecipeSpec recipe) -> registered.add(recipe.key().toString()));
        adaptation.getStationRecipes().forEach((StationRecipe recipe) -> registered.add(recipe.key().toString()));
      }
    }
    int pages = 0;
    for (GuideView.Entry entry : guide.entries()) {
      if (WALKTHROUGH_PAGES.contains(entry.id())) {
        continue;
      }
      for (GuideView.Block block : entry.blocks()) {
        if (block instanceof GuideView.Recipe recipe) {
          pages++;
          assertThat(recipe.recipe().result().icon().itemId()).as(entry.id()).isEqualTo(entry.icon().icon().itemId());
          assertThat(entry.icon().icon().customModelData()).as(entry.id()).isPositive();
        }
      }
    }
    assertThat(registered).isNotEmpty();
    assertThat(pages).isEqualTo(registered.size());
  }

  @Test
  void corePagesListTheBodiesTheCoreFits() {
    GuideView.Row fits = (GuideView.Row) entry("core-sorter").blocks().stream().filter(GuideView.Row.class::isInstance).findFirst().orElseThrow();
    assertThat(fits.items()).extracting(RecipeView.Item::name).containsExactly("Copper Golem");
    GuideView.Row guardian = (GuideView.Row) entry("core-guardian").blocks().stream().filter(GuideView.Row.class::isInstance).findFirst().orElseThrow();
    assertThat(guardian.items()).extracting(RecipeView.Item::name).containsExactly("Frost Golem", "Iron Golem", "Bone Golem");
  }

  @Test
  void runePagesDrawEachTierAsAnInfusionAfterItsCost() {
    GuideView.Entry might = entry("rune-might");
    List<GuideView.Step> steps = might.blocks().stream().filter(GuideView.Step.class::isInstance).map(GuideView.Step.class::cast).toList();
    List<RecipeView> infusions = might.blocks().stream().filter(GuideView.Recipe.class::isInstance)
        .map((GuideView.Block block) -> ((GuideView.Recipe) block).recipe()).toList();
    assertThat(steps).extracting(GuideView.Step::number).containsExactly(1, 2, 3);
    assertThat(steps).allSatisfy((GuideView.Step step) -> assertThat(step.items()).isEmpty());
    assertThat(infusions).hasSize(3).allSatisfy((RecipeView infusion) -> {
      assertThat(infusion.kind()).isEqualTo(RecipeView.Kind.STATION);
      assertThat(infusion.inputs()).hasSize(6);
      assertThat(infusion.inputs().get(0).icon().itemId()).isEqualTo("minecraft:lodestone");
      assertThat(infusion.result().name()).isEqualTo("Might Rune");
    });
    assertThat(infusions.get(0).inputs().get(1).name()).as("blank rune in the center").isEqualTo("Blank Rune");
    assertThat(infusions.get(0).inputs().subList(2, 6)).extracting((RecipeView.Item item) -> item.icon().itemId())
        .containsExactly("minecraft:iron_ingot", "minecraft:iron_ingot", "minecraft:piston", "minecraft:piston");
    assertThat(infusions).extracting(RecipeView::requiredLevel).containsExactly(1, 3, 5);
    GuideView.Entry heart = entry("masterwork-heart");
    assertThat(heart.blocks()).filteredOn(GuideView.Recipe.class::isInstance).hasSize(1);
  }

  @Test
  void everyRecipeAGuidePageNamesIsOneTheSkillLists() {
    for (Skill<?> skill : registry.getSkills()) {
      for (GuidePage page : skill.getGuide()) {
        long crafts = page.blocks().stream().filter(GuideBlock.Craft.class::isInstance).count();
        GuideView.Entry entry = entry(page.id());
        assertThat(entry.blocks().stream().filter(GuideView.Recipe.class::isInstance).count()).as(page.id()).isEqualTo(crafts);
      }
    }
  }

  @Test
  void theClosingPageListsEveryUnlockTheOtherPagesName() {
    GuideView.Entry unlocks = guide.entries().getLast();
    assertThat(unlocks.id()).isEqualTo(GuideViews.UNLOCKS);
    assertThat(unlocks.gated()).isFalse();
    int listed = 0;
    for (GuideView.Block block : unlocks.blocks()) {
      listed += ((GuideView.Row) block).items().size();
    }
    long gated = guide.entries().stream().filter(GuideView.Entry::gated).count();
    assertThat(listed).isEqualTo(gated);
  }

  private static GuideView.Entry entry(String id) {
    return guide.entries().stream().filter((GuideView.Entry entry) -> entry.id().equals(id)).findFirst()
        .orElseThrow(() -> new AssertionError("no page " + id));
  }
}

package art.arcane.adapt.client.view;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.item.StationRecipe;
import art.arcane.adapt.api.mutation.MutationTool;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.engine.mutation.tool.MutationTools;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeInABottle;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.golem.plinth.InfusionRecipe;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every adaptation that registers recipes lists each of them in the view at the level that unlocks it, with item refs
 * the client can draw; an adaptation without recipes lists none.
 */
class RecipeViewsTest {
  @TempDir
  static Path data;

  private static TestAdapt adapt;
  private static SkillRegistry registry;
  private static RegistryLookup registries;

  @BeforeAll
  static void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.start(platform, new BuiltinAddon());
    registry = adapt.core().getAdaptServer().getSkillRegistry();
    adapt.awaitTicks(registry::isRecipeRegistrationReady, 10_000L);
    registries = AdaptCore.platform().host().registries();
  }

  @AfterAll
  static void stop() {
    adapt.close();
  }

  private static Adaptation<?> adaptation(String name) {
    for (Skill<?> skill : registry.getSkills()) {
      for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(skill)) {
        if (adaptation.getId().toString().equals(name)) {
          return adaptation;
        }
      }
    }
    throw new AssertionError(name);
  }

  @Test
  void everyRecipeOfEveryAdaptationIsListedAtItsLevel() {
    Map<String, List<RecipeView>> pages = new HashMap<>();
    for (RecipeView view : RecipeViews.build(registry, UUID.randomUUID())) {
      pages.computeIfAbsent(view.adaptationId(), (String id) -> new ArrayList<>()).add(view);
    }
    int unlocking = 0;
    int total = 0;
    for (Skill<?> skill : registry.getSkills()) {
      for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(skill)) {
        List<RecipeView> views = RecipeViews.of(adaptation, registries);
        String where = adaptation.getId().toString();
        List<Integer> levels = new ArrayList<>();
        for (RecipeSpec recipe : adaptation.getRecipes()) {
          levels.add(recipe.requiredLevel());
        }
        for (int index = 0; index < adaptation.getBrewingRecipes().size(); index++) {
          levels.add(1);
        }
        for (StationRecipe station : adaptation.getStationRecipes()) {
          levels.add(station.requiredLevel());
        }
        List<Integer> crafted = new ArrayList<>();
        for (RecipeView view : views) {
          if (view.kind() != RecipeView.Kind.MIXING) {
            crafted.add(view.requiredLevel());
          }
          assertThat(view.adaptationId()).as(where).isEqualTo(ToolViews.page(adaptation));
          assertThat(view.result().empty()).as(where).isFalse();
          assertThat(view.inputs()).as(where).isNotEmpty();
          assertThat(view.requiredLevel()).as(where).isBetween(1, Math.max(1, adaptation.getMaxLevel()));
        }
        assertThat(crafted).as(where).containsExactlyInAnyOrderElementsOf(levels);
        assertThat(views.size() > levels.size()).as(where).isEqualTo(!adaptation.getMixingRecipes().isEmpty());
        if (!views.isEmpty()) {
          unlocking++;
          total += views.size();
          assertThat(pages.get(ToolViews.page(adaptation))).as(where).containsAll(views);
        }
      }
    }
    assertThat(unlocking).isGreaterThanOrEqualTo(60);
    assertThat(total).isGreaterThan(200);
    assertThat(RecipeViews.of(adaptation("adapt:agility/wall_jump"), registries)).isEmpty();
  }

  @Test
  void anUpgradesPageShowsTheRecipesOfTheOriginalsItReplacesWithTheirConditions() {
    UUID viewer = UUID.randomUUID();
    Adaptation<?> timeLord = registry.getAdaptation(TimeLord.ID);
    List<RecipeView> page = RecipeViews.page(registry, viewer, timeLord);
    List<RecipeView> bottle = RecipeViews.of(registry.getAdaptation(ChronosTimeInABottle.ID), registries);
    assertThat(bottle).isNotEmpty();

    for (RecipeView original : bottle) {
      assertThat(page).anySatisfy((RecipeView view) -> {
        assertThat(RecipeViews.sameRecipe(view, original)).isTrue();
        assertThat(view.adaptationId()).isEqualTo(ToolViews.page(timeLord));
        assertThat(view.requiredLevel()).isBetween(1, timeLord.getMaxLevel());
      });
    }
    Map<RecipeView, String> conditions = RecipeViews.conditions(registry, viewer, page);
    assertThat(conditions).isNotEmpty();
    assertThat(conditions.values()).allMatch((String condition) -> !condition.isBlank() && !condition.startsWith("adapt."));
  }

  @Test
  void aBrewsResultNamesTheBlazePowderItTakesAndThatTheIngredientGoesInByHand() {
    UUID viewer = UUID.randomUUID();
    Adaptation<?> haste = registry.getAdaptation(Id.adapt("brewing/haste"));
    List<RecipeView> page = RecipeViews.page(registry, viewer, haste);
    Map<RecipeView, String> conditions = RecipeViews.conditions(registry, viewer, page);

    List<String> brews = new ArrayList<>();
    for (RecipeView view : page) {
      if (view.kind() == RecipeView.Kind.BREWING) {
        brews.add(conditions.get(view));
      }
    }
    assertThat(brews).containsExactly("Fuel 1 blaze powder · Ingredient by hand",
        "Fuel 2 blaze powder · Ingredient by hand");
  }

  @Test
  void anAdaptationPageListsWhatTheFullListPutsOnIt() {
    UUID viewer = UUID.randomUUID();
    Map<String, List<RecipeView>> pages = new HashMap<>();
    for (RecipeView view : RecipeViews.build(registry, viewer)) {
      pages.computeIfAbsent(view.adaptationId(), (String id) -> new ArrayList<>()).add(view);
    }
    for (Skill<?> skill : registry.getSkills()) {
      for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(skill)) {
        assertThat(RecipeViews.page(registry, viewer, adaptation)).as(adaptation.getId().toString())
            .isEqualTo(pages.getOrDefault(adaptation.getId().toString(), List.of()));
      }
    }
  }

  @Test
  void everyEnabledDefaultInfusionIsAStationRecipeOnTheAdaptationThatUnlocksItAtItsLevel() {
    Map<String, List<RecipeView>> pages = new HashMap<>();
    for (RecipeView view : RecipeViews.build(registry, UUID.randomUUID())) {
      if (view.kind() == RecipeView.Kind.STATION) {
        pages.computeIfAbsent(view.adaptationId(), (String id) -> new ArrayList<>()).add(view);
      }
    }
    Set<String> unlocking = new HashSet<>();
    for (InfusionRecipe infusion : InfusionRecipe.defaults().values()) {
      unlocking.add(Id.parseAdapt(infusion.getUnlockAdaptation()).toString());
    }
    for (String borrowing : new ArrayList<>(pages.keySet())) {
      if (!unlocking.contains(borrowing)) {
        assertThat(registry.getAdaptation(Id.parse(borrowing))).as(borrowing).isInstanceOf(SkillUpgrade.class);
        pages.remove(borrowing);
      }
    }
    int infusions = 0;
    for (Map.Entry<String, InfusionRecipe> entry : InfusionRecipe.defaults().entrySet()) {
      InfusionRecipe infusion = entry.getValue();
      if (!infusion.isEnabled()) {
        continue;
      }
      infusions++;
      String page = Id.parseAdapt(infusion.getUnlockAdaptation()).toString();
      List<RecipeView> listed = pages.getOrDefault(page, List.of());
      String result = infusion.getResult();
      assertThat(listed).as(entry.getKey()).anySatisfy((RecipeView view) -> {
        assertThat(view.requiredLevel()).isEqualTo(infusion.getUnlockLevel());
        assertThat(view.inputs()).hasSize(2 + infusion.getPedestals().size());
        assertThat(view.inputs().get(0).icon().itemId()).isEqualTo("minecraft:lodestone");
        assertThat(view.result().name()).as(result).isNotEmpty();
        assertThat(pedestals(view)).isEqualTo(pedestals(infusion.getPedestals()));
      });
    }
    assertThat(pages.values().stream().mapToInt(List::size).sum()).isEqualTo(infusions);
    Map<String, List<RecipeView>> runes = new HashMap<>();
    for (RecipeView view : pages.get(InfusionRecipe.RUNIC_AUGMENTS.toString())) {
      runes.computeIfAbsent(view.group(), (String group) -> new ArrayList<>()).add(view);
    }
    assertThat(runes.values()).as("one group per rune with its three tiers").allSatisfy((List<RecipeView> tiers) -> assertThat(tiers).hasSize(3));
    assertThat(pages.keySet()).containsExactlyInAnyOrder(InfusionRecipe.RUNIC_AUGMENTS.toString(), InfusionRecipe.MASTERWORK.toString());
  }

  @Test
  void aStationRecipeListsTheStationTheCentreThenTheItemsAroundIt() {
    RecipeView heart = RecipeViews.of(adaptation("adapt:golem/masterwork"), registries).stream()
        .filter((RecipeView view) -> view.kind() == RecipeView.Kind.STATION).findFirst().orElseThrow();
    assertThat(heart.inputs()).extracting((RecipeView.Item item) -> item.icon().itemId()).containsExactly("minecraft:lodestone",
        "minecraft:heart_of_the_sea", "minecraft:diamond_block", "minecraft:iron_block", "minecraft:copper_block", "minecraft:snow_block");
    assertThat(heart.width()).isZero();
    assertThat(heart.group()).isEqualTo(heart.result().icon().itemId());
  }

  /** The items a station view sets around its centre, as sorted ids. */
  private static List<String> pedestals(RecipeView view) {
    List<String> ids = new ArrayList<>();
    for (RecipeView.Item item : view.inputs().subList(2, view.inputs().size())) {
      ids.add(item.icon().itemId());
    }
    ids.sort(null);
    return ids;
  }

  private static List<String> pedestals(List<String> materials) {
    List<String> ids = new ArrayList<>();
    for (String material : materials) {
      ids.add(Id.minecraft(material.toLowerCase(java.util.Locale.ROOT)).toString());
    }
    ids.sort(null);
    return ids;
  }

  @Test
  void apothecaryListsItsBrewsInPairsThenItsElixirThenAMixPerBottleCount() {
    List<RecipeView> views = RecipeViews.of(adaptation("adapt:brewing/upgrade/apothecary"), registries);
    assertThat(views).hasSize(13);
    assertThat(views.subList(0, 11)).extracting(RecipeView::kind).containsOnly(RecipeView.Kind.BREWING);
    assertThat(views.get(0).group()).isEqualTo(views.get(1).group()).isEqualTo("minecraft:absorption");
    assertThat(views.get(10).group()).contains(",");
    RecipeView first = views.get(0);
    assertThat(first.inputs().get(0).nameKey()).isEqualTo("item.minecraft.potion.effect.healing");
    assertThat(first.inputs().get(0).icon().spriteId())
        .isEqualTo("minecraft:textures/item/potion_overlay.png#f82423|minecraft:textures/item/potion.png");
    assertThat(first.inputs().get(1).icon().itemId()).isEqualTo("minecraft:quartz");
    RecipeView.Item result = first.result();
    assertThat(result.name()).isEqualTo("Bottled Absorption");
    assertThat(result.icon().spriteId()).startsWith("minecraft:textures/item/potion_overlay.png#808080|");
    assertThat(result.effects()).containsExactly(new RecipeView.Effect("minecraft:absorption", 0, 1200, false));
    RecipeView two = views.get(11);
    RecipeView three = views.get(12);
    assertThat(two.kind()).isEqualTo(RecipeView.Kind.MIXING);
    assertThat(two.requiredLevel()).isEqualTo(1);
    assertThat(two.inputs()).hasSize(3);
    assertThat(two.inputs().get(2).icon().itemId()).isEqualTo("minecraft:glowstone_dust");
    assertThat(three.requiredLevel()).isEqualTo(3);
    assertThat(three.inputs()).hasSize(4);
    assertThat(three.result().name()).isNotEmpty();
  }

  @Test
  void toolsDrawWithTheirOwnArtAndLooksMatchTheirRecipes() {
    for (MutationTool<?> tool : MutationTools.all(registry)) {
      List<RecipeView> views = RecipeViews.of(tool.owner(), registries);
      for (RecipeSpec recipe : tool.recipes()) {
        assertThat(MutationTools.ofRecipe(recipe.key())).as(recipe.key().toString()).isSameAs(tool);
      }
      assertThat(views).extracting(RecipeView::result).extracting(RecipeView.Item::icon).as(tool.item().id().toString()).contains(ToolViews.icon(tool));
    }
    assertThat(RecipeViews.look("architect-chalk-wand")).isEqualTo("chalk-wand");
    assertThat(RecipeViews.look("architect-measuring-tape")).isEqualTo("measuring-tape");
    assertThat(RecipeViews.look("elevator")).isEmpty();
  }

  @Test
  void shapedRecipesKeepTheirGridAndCountTheirResult() {
    RecipeView elevator = RecipeViews.of(adaptation("adapt:architect/elevator"), registries).get(0);
    assertThat(elevator.kind()).isEqualTo(RecipeView.Kind.SHAPED);
    assertThat(elevator.width()).isEqualTo(3);
    assertThat(elevator.inputs()).hasSize(9);
    assertThat(elevator.inputs().get(4).icon().itemId()).isEqualTo("minecraft:ender_pearl");
    RecipeView swap = RecipeViews.of(adaptation("adapt:axe/logswap"), registries).get(0);
    assertThat(swap.kind()).isEqualTo(RecipeView.Kind.SHAPELESS);
    assertThat(swap.result().count()).isEqualTo(8);
    RecipeView leather = RecipeViews.of(adaptation("adapt:crafting/leather"), registries).get(0);
    assertThat(leather.kind()).isEqualTo(RecipeView.Kind.COOKING);
    assertThat(leather.inputs()).extracting((RecipeView.Item item) -> item.icon().itemId())
        .containsExactly("minecraft:rotten_flesh", "minecraft:campfire");
    assertThat(RecipeCells.station(leather).icon().itemId()).isEqualTo("minecraft:campfire");
  }

  @Test
  void aPotionMadeIntoAnAdaptItemKeepsItsOwnName() {
    RecipeView bomb = RecipeViews.of(adaptation("adapt:chronos/time_bomb"), registries).get(0);
    assertThat(bomb.result().icon().itemId()).isEqualTo("minecraft:lingering_potion");
    assertThat(bomb.result().name()).isNotEmpty().doesNotContain("Potion");
  }

  @Test
  void aSlotThatTakesAnyOfSeveralItemsTurnsThroughEveryOneTheGameHas() {
    int checked = 0;
    for (Skill<?> skill : registry.getSkills()) {
      for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(skill)) {
        for (RecipeSpec recipe : adaptation.getRecipes()) {
          List<Ingredient> cells = cells(recipe);
          RecipeView view = RecipeViews.crafted(ToolViews.page(adaptation), recipe, registries);
          for (int index = 0; index < cells.size(); index++) {
            Ingredient ingredient = cells.get(index);
            Set<String> expected = ingredient == null ? Set.of() : switch (ingredient) {
              case Ingredient.AnyOf any -> ids(any.types().stream().filter((Id type) -> registries.exists(RegistryKind.ITEM, type)).toList());
              case Ingredient.Tag tag -> ids(registries.tagValues(RegistryKind.ITEM, tag.tag()));
              default -> Set.of();
            };
            if (expected.size() < 2) {
              continue;
            }
            Set<String> shown = new HashSet<>();
            for (RecipeView.Item choice : view.inputs().get(index).choices()) {
              shown.add(choice.icon().itemId());
            }
            assertThat(shown).as(recipe.key().toString()).isEqualTo(expected);
            checked++;
          }
        }
      }
    }
    assertThat(checked).isPositive();
  }

  @Test
  void aSlotShowsItsItemThenEachAlternativeInTurn() {
    RecipeView.Item planks = RecipeViews.choices(List.of(Id.minecraft("oak_planks"), Id.minecraft("birch_planks"), Id.minecraft("acacia_planks")));
    assertThat(planks.choices()).extracting((RecipeView.Item item) -> item.icon().itemId())
        .containsExactly("minecraft:oak_planks", "minecraft:birch_planks", "minecraft:acacia_planks");
    assertThat(planks.shown(0).icon().itemId()).isEqualTo("minecraft:oak_planks");
    assertThat(planks.shown(RecipeView.Item.CYCLE_TICKS).icon().itemId()).isEqualTo("minecraft:birch_planks");
    assertThat(planks.shown(3L * RecipeView.Item.CYCLE_TICKS).icon().itemId()).isEqualTo("minecraft:oak_planks");
    RecipeView.Item stick = RecipeViews.choices(List.of(Id.minecraft("stick")));
    assertThat(stick.alternatives()).isEmpty();
    assertThat(stick.shown(999)).isSameAs(stick);
  }

  /** The recipe's ingredient in each input slot its view draws, null for an empty cell. */
  private static List<Ingredient> cells(RecipeSpec recipe) {
    List<Ingredient> cells = new ArrayList<>();
    switch (recipe) {
      case RecipeSpec.Shaped shaped -> {
        int width = 0;
        for (String row : shaped.shape()) {
          width = Math.max(width, row.length());
        }
        for (String row : shaped.shape()) {
          for (int column = 0; column < width; column++) {
            cells.add(column < row.length() ? shaped.ingredients().get(row.charAt(column)) : null);
          }
        }
      }
      case RecipeSpec.Shapeless shapeless -> cells.addAll(shapeless.ingredients());
      case RecipeSpec.Cooking cooking -> cells.add(cooking.input());
      case RecipeSpec.Stonecutting cutting -> cells.add(cutting.input());
      case RecipeSpec.Smithing smithing -> {
        cells.add(smithing.template());
        cells.add(smithing.base());
        cells.add(smithing.addition());
      }
    }
    return cells;
  }

  private static Set<String> ids(Collection<Id> types) {
    Set<String> ids = new HashSet<>();
    for (Id type : types) {
      ids.add(type.toString());
    }
    return ids;
  }
}

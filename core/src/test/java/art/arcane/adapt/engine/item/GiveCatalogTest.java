package art.arcane.adapt.engine.item;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.item.GiveItem;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.golem.item.GolemItemKind;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.multiItems.MultiArmor;
import art.arcane.adapt.content.item.multiItems.OmniTool;
import art.arcane.adapt.engine.mutation.MutatedSkill;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeGameContent;
import art.arcane.adapt.testkit.FakeItems;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.director.handlers.GiveItemHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The give catalog lists every item Adapt makes, through the factories the game uses: every registered item
 * definition, every golem item kind and chalk wand, every recipe and brewing result that is not a plain vanilla stack.
 * The full id list is pinned in {@code give/give-ids.txt} so additions and removals show up in review.
 */
class GiveCatalogTest {
  /** Golem items that only exist for a real packed or dead golem of a player's roster. */
  private static final Set<GolemItemKind> OWNER_BOUND_GOLEM_KINDS = EnumSet.of(GolemItemKind.DORMANT_GOLEM,
      GolemItemKind.SHATTERED_CORE);
  /** Definitions with no useful stack outside play, and why. */
  private static final Map<Id, String> NOT_GIVEN = Map.of(
      Id.adapt("crafting/tool/prefab_crate"), "packs a Mason's Template pattern and its blocks",
      Id.adapt("mixed_splash"), "holds the effects of the splash potions a brewing stand mixed into it");
  /** Items a handler builds in play rather than a recipe or a registered item definition. */
  private static final Set<String> MADE_IN_PLAY = Set.of(
      "mutated/crafting/adapt/unarmed/hand_wraps",
      "mutated/crafting/adapt/taming/pet_collar",
      "mutated/crafting/adapt/pickaxe/chisel",
      "mutated/crafting/adapt/tragoul/kept_globe",
      "mutated/blocking/adapt/crafting/tower_shield",
      "mutated/blocking/adapt/crafting/buckler",
      "mutated/blocking/adapt/crafting/field_pavise",
      "mutated/herbalism/adapt/crafting/green_poultice",
      "mutated/rift/adapt/tragoul/banked_bone_globe",
      "mutated/rift/adapt/tragoul/banked_blood_globe");
  /** Recipes whose registered result is rebuilt from the inputs when crafted, and why. */
  private static final Map<Id, String> RESULT_BUILT_FROM_INPUTS = Map.of(
      Id.adapt("crafting/tool/prefab_crate"), "the crate is packed from the template and chest contents");

  private static final OmniTool OMNI_TOOL = new OmniTool();
  private static final MultiArmor MULTI_ARMOR = new MultiArmor();

  @TempDir
  Path dataFolder;

  @Test
  void everyItemAdaptMakesIsGivenAndEveryIdIsPinned() throws IOException {
    TestPlatform platform = TestPlatform.builder(dataFolder).build();
    platform.host().runGame(FakeGameContent.v26_3());
    try (TestAdapt adapt = TestAdapt.start(platform, new BuiltinAddon())) {
      SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
      adapt.awaitTicks(registry::isRecipeRegistrationReady, 10_000L);
      ItemOps items = platform.host().items();
      List<GiveItem> catalog = GiveCatalog.items(registry);
      Map<String, ItemRef> stacks = build(catalog);
      Set<ByteBuffer> encoded = new HashSet<>();
      for (ItemRef stack : stacks.values()) {
        encoded.add(encode(items, stack));
      }
      List<String> ids = new ArrayList<>(new TreeSet<>(stacks.keySet()));
      Path actual = Path.of("build", "give-ids.txt");
      Files.createDirectories(actual.getParent());
      Files.writeString(actual, String.join("\n", ids) + "\n", StandardCharsets.UTF_8);
      assertThat(ids).as("ids are unique").hasSize(catalog.size());
      List<String> wrong = new ArrayList<>();

      for (Map.Entry<String, ItemRef> entry : stacks.entrySet()) {
        if (entry.getValue() == null || entry.getValue().isEmpty()) {
          wrong.add(entry.getKey() + " builds no stack");
        }
      }
      List<ItemRef> made = new ArrayList<>(stacks.values());
      for (CustomItem.Definition<?> definition : AdaptItems.items()) {
        Id id = definition.id();
        if (id.equals(GolemItems.ITEM.id()) || id.equals(ArchitectChalkLine.ITEM.id()) || NOT_GIVEN.containsKey(id)) {
          continue;
        }
        if (made.stream().noneMatch(definition::is)) {
          wrong.add("no given stack is a " + id);
        }
      }
      for (GolemItemKind kind : GolemItemKind.values()) {
        if (!OWNER_BOUND_GOLEM_KINDS.contains(kind)
            && made.stream().noneMatch((ItemRef stack) -> GolemItems.kindOf(stack).orElse(null) == kind)) {
          wrong.add("no given stack is a golem " + kind.id());
        }
      }
      if (!encoded.contains(encode(items, ChalkWandItem.create(ChalkWandItem.Mode.LINE)))) {
        wrong.add("no given stack is the chalk wand");
      }
      if (!encoded.contains(encode(items, ChalkWandItem.createTape()))) {
        wrong.add("no given stack is the measuring tape");
      }
      for (Map.Entry<Id, ItemRef> result : results(registry).entrySet()) {
        ItemRef stack = result.getValue();
        if (RESULT_BUILT_FROM_INPUTS.containsKey(result.getKey()) || stack.isEmpty()
            || encode(items, stack).equals(ByteBuffer.wrap(items.encodeNbt(items.create(stack.type(), 1))))) {
          continue;
        }
        if (!encoded.contains(encode(items, stack))) {
          wrong.add("the result of " + result.getKey() + " is not given");
        }
      }
      for (Map.Entry<String, ItemRef> entry : stacks.entrySet()) {
        ItemRef stack = entry.getValue();
        if (stack != null && !stack.isEmpty() && AdaptItems.of(stack) == null && !isResult(items, registry, stack)
            && !OMNI_TOOL.isMultiItem(stack) && !MULTI_ARMOR.isMultiItem(stack) && !MADE_IN_PLAY.contains(entry.getKey())) {
          wrong.add(entry.getKey() + " is neither an Adapt item, a multi-item, a recipe result nor made in play");
        }
      }
      assertThat(wrong).as("give catalog gaps").isEmpty();
      assertThat(new GiveItemHandler().getPossibilities()).extracting(GiveItemHandler.Selection::name)
          .containsAll(ids).contains("golemancy", "brewing", "engine", "all");

      assertThat(ids).as("pinned give ids; the current list is in " + actual.toAbsolutePath()).isEqualTo(golden());
    }
  }

  @Test
  void onOlderGamesVersionGatedItemsDropOutAndTheRestStillBuild() throws IOException {
    TestPlatform platform = TestPlatform.builder(dataFolder).build();
    platform.host().runGame(FakeGameContent.v1_20_1());
    try (TestAdapt adapt = TestAdapt.start(platform, new BuiltinAddon())) {
      SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
      List<GiveItem> catalog = GiveCatalog.items(registry);
      Map<String, ItemRef> stacks = build(catalog);
      assertThat(stacks.values()).allSatisfy((ItemRef stack) -> assertThat(stack.isEmpty()).isFalse());
      assertThat(golden()).containsAll(stacks.keySet());
    }
  }

  @Test
  void anInputNamesOneIdACategoryOrEverything() {
    GiveItem orb = new GiveItem(Id.adapt("engine/experience_orb/agility"), () -> null);
    GiveItem crook = new GiveItem(Id.adapt("golemancy/crook"), () -> null);
    GiveItem core = new GiveItem(Id.adapt("golemancy/core/guardian"), () -> null);
    GiveItem addon = new GiveItem(Id.of("extra", "tools/wand"), () -> null);
    List<GiveItem> catalog = List.of(orb, crook, core, addon);

    assertThat(GiveCatalog.select(catalog, " Golemancy/Crook ")).containsExactly(crook);
    assertThat(GiveCatalog.select(catalog, "golemancy")).containsExactly(crook, core);
    assertThat(GiveCatalog.select(catalog, "extra:tools")).containsExactly(addon);
    assertThat(GiveCatalog.select(catalog, "extra:tools/wand")).containsExactly(addon);
    assertThat(GiveCatalog.select(catalog, "all")).containsExactly(orb, crook, core, addon);
    assertThat(GiveCatalog.select(catalog, "golemancy/nothing")).isEmpty();
    assertThat(GiveCatalog.completions(catalog)).containsExactly("engine/experience_orb/agility", "golemancy/crook",
        "golemancy/core/guardian", "extra:tools/wand", "engine", "golemancy", "extra:tools", "all");
  }

  @Test
  void anAmountIsSplitIntoTheItemsOwnStacksAndClamped() {
    FakeItems fake = new FakeItems();
    GiveItem pearl = new GiveItem(Id.adapt("rift/bound_ender_pearl"), () -> {
      ItemRef stack = fake.create(Id.minecraft("ender_pearl"), 1);
      stack.setMaxStackSize(16);
      return stack;
    });

    assertThat(GiveCatalog.stacks(pearl, 40)).extracting(ItemRef::amount).containsExactly(16, 16, 8);
    assertThat(GiveCatalog.stacks(pearl, 0)).extracting(ItemRef::amount).containsExactly(1);
    assertThat(GiveCatalog.stacks(pearl, -5)).extracting(ItemRef::amount).containsExactly(1);
    assertThat(GiveCatalog.stacks(pearl, Integer.MAX_VALUE)).extracting(ItemRef::amount)
        .containsOnly(16).hasSize(GiveCatalog.MAX_STACKS);
    GiveItem crook = new GiveItem(Id.adapt("golemancy/crook"), () -> {
      ItemRef stack = fake.create(Id.minecraft("stick"), 1);
      stack.setMaxStackSize(1);
      return stack;
    });
    assertThat(GiveCatalog.stacks(crook, 100)).extracting(ItemRef::amount).containsOnly(1).hasSize(GiveCatalog.MAX_STACKS);
  }

  @Test
  void brewsAreGivenUnderBrewingByTheirRecipeName() {
    assertThat(GiveCatalog.brewId(Id.adapt("brewing-absorption-1"))).isEqualTo(Id.adapt("brewing/absorption_1"));
    assertThat(GiveCatalog.brewId(Id.of("extra", "tonic"))).isEqualTo(Id.of("extra", "brewing/tonic"));
  }

  private static Map<String, ItemRef> build(List<GiveItem> catalog) {
    Map<String, ItemRef> stacks = new LinkedHashMap<>();
    for (GiveItem item : catalog) {
      stacks.put(GiveCatalog.name(item.id()), item.create());
    }
    return stacks;
  }

  private static boolean isResult(ItemOps items, SkillRegistry registry, ItemRef stack) {
    ByteBuffer wanted = encode(items, stack);
    for (ItemRef result : results(registry).values()) {
      if (!result.isEmpty() && encode(items, result).equals(wanted)) {
        return true;
      }
    }
    return false;
  }

  /** Every enabled recipe and brewing result, by recipe id. */
  private static Map<Id, ItemRef> results(SkillRegistry registry) {
    Map<Id, ItemRef> results = new LinkedHashMap<>();
    List<Adaptation<?>> adaptations = new ArrayList<>();
    for (Skill<?> skill : registry.getSkills()) {
      if (skill.isEnabled() && !(skill instanceof MutatedSkill)) {
        for (RecipeSpec recipe : skill.getRecipes()) {
          results.put(recipe.key(), recipe.result());
        }
        for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(skill)) {
          if (adaptation.isEnabled()) {
            adaptations.add(adaptation);
          }
        }
      }
    }
    registry.refreshSignatures();
    for (MutatedSkill mutated : registry.getBuiltMutatedSkills()) {
      for (Signature<?> signature : mutated.getSignatures()) {
        if (signature.usable()) {
          adaptations.add(signature);
        }
      }
    }
    for (Adaptation<?> adaptation : adaptations) {
      for (RecipeSpec recipe : adaptation.getRecipes()) {
        results.put(recipe.key(), recipe.result());
      }
      for (BrewingRecipe recipe : adaptation.getBrewingRecipes()) {
        results.put(recipe.id(), recipe.result());
      }
    }
    return results;
  }

  private static ByteBuffer encode(ItemOps items, ItemRef stack) {
    return ByteBuffer.wrap(items.encodeNbt(stack.copyWithAmount(1)));
  }

  private static List<String> golden() throws IOException {
    try (InputStream in = GiveCatalogTest.class.getResourceAsStream("/give/give-ids.txt")) {
      if (in == null) {
        return List.of();
      }
      return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
          .filter((String line) -> !line.isBlank()).toList();
    }
  }
}

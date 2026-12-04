package art.arcane.adapt.client.view;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.item.MixingRecipe;
import art.arcane.adapt.api.item.StationRecipe;
import art.arcane.adapt.engine.mutation.tool.MutationTools;

import art.arcane.adapt.api.mutation.MutationTool;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.client.protocol.FrameLimits;
import art.arcane.adapt.engine.mutation.MutatedSkill;

import art.arcane.adapt.engine.skill.LegacyContentNames;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.engine.potion.BrewingTask;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.GuiMessages;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.engine.item.look.ItemLook;
import art.arcane.adapt.util.common.misc.CustomModelPort;
import art.arcane.adapt.util.common.misc.ItemLooks;
import art.arcane.volmlib.util.localization.LanguageAudience;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;

/**
 * Builds the {@link RecipeView}s every enabled adaptation unlocks, in the viewer's language: its crafting, cooking,
 * stonecutting and smithing recipes, its brews, for an adaptation that mixes potions one mix per level at which the
 * number of bottles it takes changes, and its station recipes.
 */
public final class RecipeViews {
  private static final String POTION_TEXTURES = "minecraft:textures/item/";
  private static final int WATER = 0x385DC6;
  private static final Map<String, Integer> VANILLA_POTIONS = Map.of(
      "awkward", WATER,
      "healing", 0xF82423,
      "night_vision", 0xC2FF66,
      "regeneration", 0xCD5CAB,
      "swiftness", 0x33EBFF,
      "weakness", 0x484D48);

  private RecipeViews() {
  }

  /**
   * Every enabled adaptation's recipes, adaptation by adaptation in registry order, then those of the pair abilities of
   * every mutated skill, each on the page of the mutated adaptation it stands for.
   */
  public static List<RecipeView> build(SkillRegistry registry, UUID viewer) {
    return LanguageAudience.call(viewer, () -> {
      RegistryLookup registries = AdaptCore.platform().host().registries();
      List<RecipeView> views = new ArrayList<>();
      for (Skill<?> skill : registry.getSkills()) {
        if (!skill.isEnabled()) {
          continue;
        }
        for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(skill)) {
          if (adaptation.isEnabled()) {
            views.addAll(of(adaptation, registries));
            views.addAll(borrowed(adaptation, registries, registry::getAdaptation));
          }
        }
      }
      for (MutatedSkill mutated : registry.getBuiltMutatedSkills()) {
        for (Signature<?> signature : mutated.getSignatures()) {
          if (signature.usable()) {
            views.addAll(of(signature, registries));
            views.addAll(borrowed(signature, registries, registry::getAdaptation));
          }
        }
      }
      return List.copyOf(views);
    });
  }

  /** The recipes the page of {@code adaptation} shows, as {@link #build} lists them for it. */
  public static List<RecipeView> page(SkillRegistry registry, UUID viewer, Adaptation<?> adaptation) {
    return LanguageAudience.call(viewer, () -> {
      RegistryLookup registries = AdaptCore.platform().host().registries();
      String page = ToolViews.page(adaptation);
      List<RecipeView> views = new ArrayList<>();
      if (adaptation.isEnabled() && adaptation.getSkill().isEnabled()) {
        views.addAll(of(adaptation, registries));
        views.addAll(borrowed(adaptation, registries, registry::getAdaptation));
      }
      for (MutatedSkill mutated : registry.getBuiltMutatedSkills()) {
        for (Signature<?> signature : mutated.getSignatures()) {
          if (signature.usable() && ToolViews.page(signature).equals(page)) {
            views.addAll(of(signature, registries));
            views.addAll(borrowed(signature, registries, registry::getAdaptation));
          }
        }
      }
      return List.copyOf(views);
    });
  }

  /**
   * The recipes {@code adaptation} unlocks, grouped and ordered as its page shows them: groups by the lowest level any
   * of their recipes needs, then by first appearance; within a group by level, then registration.
   */
  public static List<RecipeView> of(Adaptation<?> adaptation, RegistryLookup registries) {
    String page = ToolViews.page(adaptation);
    List<RecipeView> views = new ArrayList<>();
    for (RecipeSpec recipe : adaptation.getRecipes()) {
      views.add(crafted(page, recipe, registries));
    }
    for (BrewingRecipe brew : adaptation.getBrewingRecipes()) {
      views.add(brewed(page, brew, registries));
    }
    for (MixingRecipe mix : adaptation.getMixingRecipes()) {
      views.add(mix(page, mix));
    }
    for (StationRecipe station : adaptation.getStationRecipes()) {
      views.add(station(page, station, registries));
    }
    return ordered(views);
  }

  /**
   * What a craft of each of {@code views} needs beyond its grid, in the viewer's language, for the views whose recipe
   * states a {@linkplain Adaptation#recipeCondition condition}, and for every brew its blaze powder and hand-placed
   * ingredient; a view matches a recipe by kind, grid and result.
   */
  public static Map<RecipeView, String> conditions(SkillRegistry registry, UUID viewer, List<RecipeView> views) {
    return Text.renderFor(viewer, () -> {
      RegistryLookup registries = AdaptCore.platform().host().registries();
      Map<RecipeView, String> conditions = new HashMap<>();
      List<Adaptation<?>> owners = new ArrayList<>();
      for (Skill<?> skill : registry.getSkills()) {
        owners.addAll(SkillHost.ownedAdaptations(skill));
      }
      for (MutatedSkill mutated : registry.getBuiltMutatedSkills()) {
        owners.addAll(mutated.getSignatures());
      }
      for (Adaptation<?> owner : owners) {
        for (RecipeSpec recipe : owner.getRecipes()) {
          Optional<Text> condition = owner.recipeCondition(recipe.key());
          if (condition.isEmpty()) {
            continue;
          }
          RecipeView made = crafted("", recipe, registries);
          for (RecipeView view : views) {
            if (sameRecipe(view, made)) {
              conditions.put(view, condition.get().resolve());
            }
          }
        }
        for (BrewingRecipe brew : owner.getBrewingRecipes()) {
          RecipeView made = brewed("", brew, registries);
          for (RecipeView view : views) {
            if (sameRecipe(view, made)) {
              conditions.put(view, AdaptLanguage.text(GuiMessages.BREW_NEEDS,
                  trusted("fuel", String.valueOf(BrewingTask.blazePowder(brew.fuelCost())))));
            }
          }
        }
      }
      return Map.copyOf(conditions);
    });
  }

  private static RecipeView brewed(String page, BrewingRecipe brew, RegistryLookup registries) {
    return new RecipeView(page, RecipeView.Kind.BREWING, 1, brewGroup(brew), 0,
        List.of(item(brew.basePotion(), registries), plain(brew.ingredient(), 1)), item(brew.result(), registries));
  }

  static boolean sameRecipe(RecipeView a, RecipeView b) {
    return a.kind() == b.kind() && a.width() == b.width() && a.inputs().equals(b.inputs()) && a.result().equals(b.result());
  }

  /**
   * The recipes the page of {@code adaptation} also shows though another adaptation registered them: for an upgrade,
   * those of the originals it replaces, each at the first upgrade level that lends the level it needs; for a mutation
   * ability's signature, those of the adaptations it {@linkplain Signature#requires requires}, open from level 1.
   */
  static List<RecipeView> borrowed(Adaptation<?> adaptation, RegistryLookup registries,
                                   Function<Id, Adaptation<?>> adaptations) {
    String page = ToolViews.page(adaptation);
    List<RecipeView> views = new ArrayList<>();
    if (adaptation instanceof SkillUpgrade<?> upgrade && upgrade.getSkill() != null) {
      for (Adaptation<?> original : upgrade.getSkill().getAdaptations()) {
        if (original.isEnabled() && upgrade.isSource(original)) {
          for (RecipeView view : of(original, registries)) {
            views.add(moved(view, page, lendingLevel(upgrade, original, view.requiredLevel())));
          }
        }
      }
    } else if (adaptation instanceof Signature<?> signature) {
      for (Id id : signature.getRequired()) {
        Adaptation<?> required = adaptations.apply(id);
        if (required != null && required.isEnabled()) {
          for (RecipeView view : of(required, registries)) {
            views.add(moved(view, page, 1));
          }
        }
      }
    }
    return views;
  }

  /** The first level of {@code upgrade} that lends {@code original} at least {@code needed}; its top level when none does. */
  static int lendingLevel(SkillUpgrade<?> upgrade, Adaptation<?> original, int needed) {
    for (int level = 1; level < upgrade.getMaxLevel(); level++) {
      if (upgrade.lend(original, level) >= needed) {
        return level;
      }
    }
    return Math.max(1, upgrade.getMaxLevel());
  }

  private static RecipeView moved(RecipeView view, String page, int requiredLevel) {
    return new RecipeView(page, view.kind(), requiredLevel, view.group(), view.width(), view.inputs(), view.result());
  }

  private static List<RecipeView> ordered(List<RecipeView> views) {
    Map<String, Integer> lowest = new LinkedHashMap<>();
    for (RecipeView view : views) {
      lowest.merge(view.group(), view.requiredLevel(), Math::min);
    }
    List<String> groups = new ArrayList<>(lowest.keySet());
    List<RecipeView> sorted = new ArrayList<>(views);
    sorted.sort(Comparator.comparingInt((RecipeView view) -> lowest.get(view.group()))
        .thenComparingInt((RecipeView view) -> groups.indexOf(view.group()))
        .thenComparingInt(RecipeView::requiredLevel));
    return List.copyOf(sorted);
  }

  private static RecipeView mix(String page, MixingRecipe mix) {
    List<RecipeView.Item> inputs = new ArrayList<>();
    RecipeView.Item bottle = potion(mix.bottle(), WATER, "", nameKey(mix.bottle(), null), List.of());
    for (int index = 0; index < mix.bottles(); index++) {
      inputs.add(bottle);
    }
    inputs.add(plain(mix.ingredient(), 1));
    return new RecipeView(page, RecipeView.Kind.MIXING, mix.level(), "mix", 0, inputs,
        potion(mix.bottle(), mix.color().packed(), CatalogViews.plain(mix.name()), "", List.of()));
  }

  /**
   * {@code recipe} as the page of adaptation {@code page} draws it: the station block, the centre, then what goes around it.
   * The tiers of one item, such as a rune's three, share a group.
   */
  public static RecipeView station(String page, StationRecipe recipe, RegistryLookup registries) {
    List<RecipeView.Item> inputs = new ArrayList<>(2 + recipe.surroundings().size());
    inputs.add(plain(recipe.station(), 1));
    inputs.add(ingredient(recipe.center(), registries));
    inputs.addAll(ingredients(recipe.surroundings(), registries));
    RecipeView.Item result = item(recipe.result(), registries);
    return new RecipeView(page, RecipeView.Kind.STATION, recipe.requiredLevel(), result.icon().itemId(), 0, inputs, result);
  }

  /** {@code recipe} as the page of adaptation {@code page} draws it. */
  public static RecipeView crafted(String page, RecipeSpec recipe, RegistryLookup registries) {
    RecipeView.Item result = result(recipe, registries);
    return switch (recipe) {
      case RecipeSpec.Shaped shaped -> {
        int width = 0;
        for (String row : shaped.shape()) {
          width = Math.max(width, row.length());
        }
        List<RecipeView.Item> cells = new ArrayList<>();
        for (String row : shaped.shape()) {
          for (int column = 0; column < width; column++) {
            Ingredient ingredient = column < row.length() ? shaped.ingredients().get(row.charAt(column)) : null;
            cells.add(ingredient == null ? RecipeView.Item.NONE : ingredient(ingredient, registries));
          }
        }
        yield new RecipeView(page, RecipeView.Kind.SHAPED, recipe.requiredLevel(), madeOf(result), width, cells, result);
      }
      case RecipeSpec.Shapeless shapeless -> {
        List<RecipeView.Item> inputs = ingredients(shapeless.ingredients(), registries);
        yield new RecipeView(page, RecipeView.Kind.SHAPELESS, recipe.requiredLevel(), madeOf(result), 0, inputs, result);
      }
      case RecipeSpec.Cooking cooking -> new RecipeView(page, RecipeView.Kind.COOKING, recipe.requiredLevel(), madeOf(result), 0,
          List.of(ingredient(cooking.input(), registries), plain(cookedAt(cooking.station()), 1)), result);
      case RecipeSpec.Stonecutting cutting -> single(page, RecipeView.Kind.STONECUTTING, recipe, cutting.input(), result, registries);
      case RecipeSpec.Smithing smithing -> {
        List<RecipeView.Item> inputs = List.of(
            smithing.template() == null ? RecipeView.Item.NONE : ingredient(smithing.template(), registries),
            ingredient(smithing.base(), registries), ingredient(smithing.addition(), registries));
        yield new RecipeView(page, RecipeView.Kind.SMITHING, recipe.requiredLevel(), madeOf(result), 0, inputs, result);
      }
    };
  }

  private static RecipeView single(String page, RecipeView.Kind kind, RecipeSpec recipe, Ingredient input, RecipeView.Item result,
                                   RegistryLookup registries) {
    List<RecipeView.Item> inputs = List.of(ingredient(input, registries));
    return new RecipeView(page, kind, recipe.requiredLevel(), madeOf(result), 0, inputs, result);
  }

  /** The block {@code station} stands for. */
  private static Id cookedAt(RecipeSpec.CookingStation station) {
    return switch (station) {
      case FURNACE -> Id.minecraft("furnace");
      case SMOKER -> Id.minecraft("smoker");
      case BLAST_FURNACE -> Id.minecraft("blast_furnace");
      case CAMPFIRE -> Id.minecraft("campfire");
    };
  }

  private static List<RecipeView.Item> ingredients(List<Ingredient> ingredients, RegistryLookup registries) {
    List<RecipeView.Item> items = new ArrayList<>(ingredients.size());
    for (Ingredient ingredient : ingredients) {
      items.add(ingredient(ingredient, registries));
    }
    return items;
  }

  /** What a recipe makes, so the many ways a skill makes one item sit together. */
  private static String madeOf(RecipeView.Item result) {
    return result.icon().itemId() + "#" + result.icon().customModelData();
  }

  /** The effects a brew makes, so a brew and its stronger brew sit together and an elixir of several stands apart. */
  private static String brewGroup(BrewingRecipe brew) {
    TreeSet<String> types = new TreeSet<>();
    for (EffectInstance effect : brew.result().potionContents().map(PotionContents::customEffects).orElse(List.of())) {
      types.add(effect.type().toString());
    }
    return types.isEmpty() ? brew.id().toString() : String.join(",", types);
  }

  private static RecipeView.Item ingredient(Ingredient ingredient, RegistryLookup registries) {
    return switch (ingredient) {
      case Ingredient.AnyOf any -> choices(present(any.types(), registries));
      case Ingredient.Tag tag -> choices(tagMembers(tag.tag(), registries));
      case Ingredient.Exact exact -> item(exact.item().copyWithAmount(1), registries);
      case Ingredient.Matching matching -> item(matching.example().copyWithAmount(1), registries);
    };
  }

  /** The items of {@code types} the running game has, in id order; all of them when it has none. */
  private static List<Id> present(Set<Id> types, RegistryLookup registries) {
    List<Id> present = new ArrayList<>();
    for (Id type : new TreeSet<>(types)) {
      if (registries.exists(RegistryKind.ITEM, type)) {
        present.add(type);
      }
    }
    return present.isEmpty() ? List.copyOf(new TreeSet<>(types)) : present;
  }

  /**
   * The tag's members in id order with a white member first when it has one, as wool shows as white wool first; the tag
   * itself when the running game puts nothing in it.
   */
  private static List<Id> tagMembers(Id tag, RegistryLookup registries) {
    List<Id> members = new ArrayList<>(new TreeSet<>(registries.tagValues(RegistryKind.ITEM, tag)));
    if (members.isEmpty()) {
      return List.of(tag);
    }
    for (Id member : members) {
      if (member.path().startsWith("white_")) {
        members.remove(member);
        members.addFirst(member);
        break;
      }
    }
    return members;
  }

  /** The first of {@code types} with the rest, up to the frame's limit, as the alternatives its slot turns through. */
  static RecipeView.Item choices(List<Id> types) {
    List<RecipeView.Item> alternatives = new ArrayList<>();
    for (Id type : types.subList(1, Math.min(types.size(), FrameLimits.MAX_RECIPE_ALTERNATIVES + 1))) {
      alternatives.add(plain(type, 1));
    }
    return new RecipeView.Item(IconRef.item(types.getFirst().toString()), "", "", 1, List.of(), alternatives);
  }

  private static RecipeView.Item plain(Id type, int count) {
    return new RecipeView.Item(IconRef.item(type.toString()), "", "", count, List.of());
  }

  /** A recipe's result, drawn with the client mod's own look when the recipe makes an Adapt item that has one. */
  private static RecipeView.Item result(RecipeSpec recipe, RegistryLookup registries) {
    RecipeView.Item item = item(recipe.result(), registries);
    MutationTool<?> tool = MutationTools.ofRecipe(recipe.key());
    String look = tool != null ? LegacyContentNames.of(tool.item().id()) : look(recipe.key().path());
    if (look.isEmpty() || !item.effects().isEmpty()) {
      return item;
    }
    IconRef icon = item.icon();
    String sprite = tool != null ? IconSprites.tool(tool.item().id()) : icon.spriteId();
    return new RecipeView.Item(new IconRef(icon.itemId(), ItemLooks.number(look), icon.itemModelId(), sprite), item.name(),
        item.nameKey(), item.count(), item.effects());
  }

  /** The longest {@link ItemLooks} key the recipe key names, as {@code tool-swords-whetstone-keen} names a whetstone. */
  static String look(String recipePath) {
    String found = "";
    for (ItemLook look : ItemLooks.LOOKS) {
      String key = look.id().path();
      boolean named = recipePath.equals(key) || recipePath.startsWith(key + "-") || recipePath.endsWith("-" + key);
      if (named && key.length() > found.length()) {
        found = key;
      }
    }
    return found;
  }

  private static RecipeView.Item item(ItemRef stack, RegistryLookup registries) {
    Optional<PotionContents> potion = stack.potionContents();
    if (potion.isPresent() && isPotion(stack.type())) {
      PotionContents contents = potion.get();
      if (contents.customEffects().isEmpty() && contents.potion() != null) {
        return potion(stack.type(), VANILLA_POTIONS.getOrDefault(contents.potion().path().replaceFirst("^(strong|long)_", ""), WATER),
            stack.hasDisplayName() ? CatalogViews.plain(stack.displayName()) : "", nameKey(stack.type(), contents.potion()),
            effects(registries.potionEffects(contents.potion()), registries));
      }
      String name = contents.name() != null ? contents.name() : stack.hasDisplayName() ? stack.displayName() : "";
      return potion(stack.type(), contents.color() == null ? WATER : contents.color().packed(), CatalogViews.plain(name),
          nameKey(stack.type(), contents.potion()), effects(contents.customEffects(), registries));
    }
    Id model = stack.itemModel();
    int look = AdaptPorts.get(CustomModelPort.class, CustomModelPort.NONE).customModelData(stack);
    return new RecipeView.Item(new IconRef(stack.type().toString(), look, model == null ? null : model.toString(), null),
        stack.hasDisplayName() ? CatalogViews.plain(stack.displayName()) : "", "", Math.max(1, stack.amount()), List.of());
  }

  private static boolean isPotion(Id type) {
    return type.namespace().equals(Id.MINECRAFT) && (type.path().equals("potion") || type.path().equals("splash_potion")
        || type.path().equals("lingering_potion"));
  }

  /** A bottle of {@code type} drawn from the vanilla bottle and its liquid tinted {@code color}. */
  private static RecipeView.Item potion(Id type, int color, String name, String nameKey, List<RecipeView.Effect> effects) {
    String sprite = IconSprites.stack(IconSprites.tinted(POTION_TEXTURES + "potion_overlay.png", color),
        POTION_TEXTURES + type.path() + ".png");
    return new RecipeView.Item(new IconRef(type.toString(), 0, null, sprite), name, nameKey, 1, effects);
  }

  /** The vanilla language key of a bottle of {@code type} holding {@code potion}, or of the bare bottle for none. */
  private static String nameKey(Id type, Id potion) {
    String bottle = "item." + type.namespace() + "." + type.path();
    return potion == null ? bottle : bottle + ".effect." + potion.path().replaceFirst("^(strong|long)_", "");
  }

  private static List<RecipeView.Effect> effects(List<EffectInstance> effects, RegistryLookup registries) {
    List<RecipeView.Effect> views = new ArrayList<>(effects.size());
    for (EffectInstance effect : effects) {
      views.add(new RecipeView.Effect(effect.type().toString(), effect.amplifier(),
          registries.isInstantEffect(effect.type()) ? 0 : effect.durationTicks(),
          registries.effectCategory(effect.type()) == EffectCategory.HARMFUL));
    }
    return views;
  }
}

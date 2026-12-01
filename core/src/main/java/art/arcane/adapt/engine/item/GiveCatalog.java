package art.arcane.adapt.engine.item;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.item.GiveItem;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.engine.mutation.MutatedSkill;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Every item {@code /adapt give} hands out, and the recipe viewer lists: one Experience Orb and one Knowledge Orb
 * per enabled skill, the items every enabled adaptation, upgrade and built signature registered, and the result of
 * each of their brewing recipes. An Adapt id is named without its {@code adapt:} namespace.
 */
public final class GiveCatalog {
  private static final String ALL = "all";
  private static final String ENGINE = "engine";
  /** What an orb from the catalog holds, the default of {@code /adapt experience} and {@code /adapt knowledge}. */
  private static final int ORB_AMOUNT = 10;
  /** The most stacks of one item a single give hands out: a full inventory. */
  public static final int MAX_STACKS = 36;
  private static final String BREWING = "brewing";
  private static final String BREWING_RECIPE_PREFIX = "brewing-";

  private GiveCatalog() {
  }

  /** The items in order, each id once: the orbs, then skill by skill each adaptation's items and brews. */
  public static List<GiveItem> items(SkillRegistry registry) {
    Map<Id, GiveItem> items = new LinkedHashMap<>();
    for (Skill<?> skill : registry.getSkills()) {
      if (skill instanceof MutatedSkill || !skill.isEnabled()) {
        continue;
      }
      String line = SkillHost.lineKey(skill);
      String suffix = skillSuffix(skill.getId());
      add(items, new GiveItem(Id.adapt(ENGINE + "/experience_orb/" + suffix),
          () -> ExperienceOrb.with(Map.of(line, (double) ORB_AMOUNT))));
      add(items, new GiveItem(Id.adapt(ENGINE + "/knowledge_orb/" + suffix),
          () -> KnowledgeOrb.with(Map.of(line, ORB_AMOUNT))));
    }
    for (Skill<?> skill : registry.getSkills()) {
      if (skill instanceof MutatedSkill || !skill.isEnabled()) {
        continue;
      }
      for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(skill)) {
        if (adaptation.isEnabled()) {
          addAll(items, adaptation);
        }
      }
    }
    registry.refreshSignatures();
    for (MutatedSkill mutated : registry.getBuiltMutatedSkills()) {
      for (Signature<?> signature : mutated.getSignatures()) {
        if (signature.usable()) {
          addAll(items, signature);
        }
      }
    }
    return List.copyOf(items.values());
  }

  /** How an id is typed: an Adapt id by its path, any other with its namespace. */
  public static String name(Id id) {
    return id.namespace().equals(Id.ADAPT) ? id.path() : id.toString();
  }

  /** The category an id is given under with the rest of it: its first path segment, with any other namespace. */
  public static String category(Id id) {
    String name = name(id);
    int slash = name.indexOf('/');
    return slash < 0 ? name : name.substring(0, slash);
  }

  /** The items {@code input} names: one id, every item of a category, or {@link #ALL}; empty when it names none. */
  public static List<GiveItem> select(List<GiveItem> items, String input) {
    String typed = input == null ? "" : input.trim().toLowerCase(Locale.ROOT);
    if (typed.equals(ALL)) {
      return items;
    }
    for (GiveItem item : items) {
      if (name(item.id()).equals(typed)) {
        return List.of(item);
      }
    }
    List<GiveItem> category = new ArrayList<>();
    for (GiveItem item : items) {
      if (category(item.id()).equals(typed)) {
        category.add(item);
      }
    }
    return List.copyOf(category);
  }

  /** Every id, then every category, then {@link #ALL}. */
  public static List<String> completions(List<GiveItem> items) {
    Set<String> ids = new LinkedHashSet<>();
    Set<String> categories = new LinkedHashSet<>();
    for (GiveItem item : items) {
      ids.add(name(item.id()));
      categories.add(category(item.id()));
    }
    List<String> completions = new ArrayList<>(ids);
    for (String category : categories) {
      if (!ids.contains(category)) {
        completions.add(category);
      }
    }
    completions.add(ALL);
    return List.copyOf(completions);
  }

  /** {@code amount} of {@code item}, at least one and at most {@link #MAX_STACKS} full stacks, in stacks no larger than the item stacks to. */
  public static List<ItemRef> stacks(GiveItem item, int amount) {
    ItemRef template = item.create();
    int stackSize = Math.max(1, template.maxStackSize());
    int total = Math.max(1, Math.min(MAX_STACKS * stackSize, amount));
    List<ItemRef> stacks = new ArrayList<>((total + stackSize - 1) / stackSize);
    for (int remaining = total; remaining > 0; remaining -= stackSize) {
      stacks.add(template.copyWithAmount(Math.min(remaining, stackSize)));
    }
    return stacks;
  }

  private static void addAll(Map<Id, GiveItem> items, Adaptation<?> adaptation) {
    for (GiveItem item : adaptation.getGiveItems()) {
      add(items, item);
    }
    for (BrewingRecipe recipe : adaptation.getBrewingRecipes()) {
      add(items, new GiveItem(brewId(recipe.id()), () -> recipe.result().copyWithAmount(1)));
    }
  }

  /** {@code adapt:brewing-absorption-1} is given as {@code brewing/absorption_1}. */
  static Id brewId(Id recipe) {
    String path = recipe.path();
    if (path.startsWith(BREWING_RECIPE_PREFIX)) {
      path = path.substring(BREWING_RECIPE_PREFIX.length());
    }
    return Id.of(recipe.namespace(), BREWING + "/" + path.replace('-', '_'));
  }

  private static String skillSuffix(Id skill) {
    return skill.namespace().equals(Id.ADAPT) ? skill.path() : skill.namespace() + "/" + skill.path();
  }

  private static void add(Map<Id, GiveItem> items, GiveItem item) {
    items.putIfAbsent(item.id(), item);
  }
}

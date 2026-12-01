package art.arcane.adapt.client.view;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.GuideBlock;
import art.arcane.adapt.api.content.GuideItem;
import art.arcane.adapt.api.content.GuidePage;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.item.StationRecipe;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.GuideMessages;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.misc.ItemLooks;
import art.arcane.volmlib.util.localization.LanguageAudience;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;

/**
 * The guides of every enabled skill that has one, in the viewer's language, for the client book, the pack pages and
 * the chest menus. Each guide ends with a page listing which adaptation level unlocks which of its pages.
 */
public final class GuideViews {
  /** The id of the page every guide ends with. */
  public static final String UNLOCKS = "unlocks";

  private GuideViews() {
  }

  public static List<GuideView> build(SkillRegistry registry, UUID viewer) {
    return LanguageAudience.call(viewer, () -> {
      RegistryLookup registries = AdaptCore.platform().host().registries();
      List<GuideView> guides = new ArrayList<>();
      for (Skill<?> skill : registry.getSkills()) {
        if (skill.isEnabled()) {
          List<GuidePage> pages = skill.getGuide();
          if (!pages.isEmpty()) {
            guides.add(guide(registry, skill, pages, registries));
          }
        }
      }
      return List.copyOf(guides);
    });
  }

  /** {@code skill}'s guide made of {@code pages}, in the current audience's language. */
  static GuideView guide(SkillRegistry registry, Skill<?> skill, List<GuidePage> pages, RegistryLookup registries) {
    Map<Id, RecipeView> recipes = recipes(skill, registries);
    List<GuideView.Entry> entries = new ArrayList<>();
    for (GuidePage page : pages) {
      Adaptation<?> adaptation = page.adaptation() == null ? null : registry.getAdaptation(page.adaptation());
      if (page.adaptation() != null && (adaptation == null || !adaptation.isEnabled())) {
        continue;
      }
      String unlock = adaptation == null ? "" : AdaptLanguage.text(GuideMessages.UNLOCK,
          trusted("adaptation", CatalogViews.plain(adaptation.getShortName(page.level()))));
      entries.add(new GuideView.Entry(page.id(), page.section().resolve(), item(page.icon()), page.title().resolve(),
          adaptation == null ? "" : adaptation.getId().toString(), page.level(), unlock, blocks(page, recipes)));
    }
    entries.add(unlocks(registry, skill, pages, entries));
    return new GuideView(SkillHost.lineKey(skill), entries);
  }

  private static List<GuideView.Block> blocks(GuidePage page, Map<Id, RecipeView> recipes) {
    List<GuideView.Block> blocks = new ArrayList<>();
    int step = 0;
    for (GuideBlock block : page.blocks()) {
      switch (block) {
        case GuideBlock.Line line -> blocks.add(new GuideView.Line(line.text().resolve()));
        case GuideBlock.Craft craft -> {
          RecipeView recipe = recipes.get(craft.recipe());
          if (recipe != null) {
            blocks.add(new GuideView.Recipe(recipe));
          }
        }
        case GuideBlock.Step made -> blocks.add(new GuideView.Step(++step, made.text().resolve(), items(made.items()),
            made.result() == null ? RecipeView.Item.NONE : item(made.result())));
        case GuideBlock.Row row -> blocks.add(new GuideView.Row(row.label().resolve(), items(row.items())));
      }
    }
    return blocks;
  }

  /** Every recipe and station recipe an enabled adaptation of {@code skill} lists, by key, as its own page draws it. */
  private static Map<Id, RecipeView> recipes(Skill<?> skill, RegistryLookup registries) {
    Map<Id, RecipeView> recipes = new LinkedHashMap<>();
    for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(skill)) {
      if (!adaptation.isEnabled()) {
        continue;
      }
      for (RecipeSpec recipe : adaptation.getRecipes()) {
        recipes.putIfAbsent(recipe.key(), RecipeViews.crafted(ToolViews.page(adaptation), recipe, registries));
      }
      for (StationRecipe recipe : adaptation.getStationRecipes()) {
        recipes.putIfAbsent(recipe.key(), RecipeViews.station(ToolViews.page(adaptation), recipe, registries));
      }
    }
    return recipes;
  }

  /** The closing page: one row per adaptation level that unlocks pages, naming it and showing their icons. */
  private static GuideView.Entry unlocks(SkillRegistry registry, Skill<?> skill, List<GuidePage> pages, List<GuideView.Entry> entries) {
    List<Adaptation<?>> order = SkillHost.ownedAdaptations(skill);
    List<GuideView.Entry> gated = new ArrayList<>();
    for (GuideView.Entry entry : entries) {
      if (entry.gated()) {
        gated.add(entry);
      }
    }
    gated.sort(Comparator.comparingInt((GuideView.Entry entry) -> position(order, entry.adaptationId()))
        .thenComparingInt(GuideView.Entry::level));
    Map<String, List<RecipeView.Item>> rows = new LinkedHashMap<>();
    for (GuideView.Entry entry : gated) {
      Adaptation<?> adaptation = registry.getAdaptation(Id.parse(entry.adaptationId()));
      String label = CatalogViews.plain(adaptation.getShortName(entry.level()));
      rows.computeIfAbsent(label, (String ignored) -> new ArrayList<>()).add(entry.icon());
    }
    List<GuideView.Block> blocks = new ArrayList<>();
    for (Map.Entry<String, List<RecipeView.Item>> row : rows.entrySet()) {
      blocks.add(new GuideView.Row(row.getKey(), row.getValue()));
    }
    RecipeView.Item icon = pages.isEmpty() ? RecipeView.Item.NONE : item(pages.get(0).icon());
    return new GuideView.Entry(UNLOCKS, AdaptLanguage.text(GuideMessages.UNLOCKS_SECTION), icon,
        AdaptLanguage.text(GuideMessages.UNLOCKS_TITLE), "", 0, "", blocks);
  }

  private static int position(List<Adaptation<?>> order, String adaptationId) {
    for (int index = 0; index < order.size(); index++) {
      if (order.get(index).getId().toString().equals(adaptationId)) {
        return index;
      }
    }
    return order.size();
  }

  private static List<RecipeView.Item> items(List<GuideItem> items) {
    List<RecipeView.Item> views = new ArrayList<>(items.size());
    for (GuideItem item : items) {
      views.add(item(item));
    }
    return views;
  }

  /** {@code item} as a slot draws it: its material wearing its look, under its own name when it has one. */
  static RecipeView.Item item(GuideItem item) {
    int look = item.look() == null ? 0 : ItemLooks.number(item.look());
    String name = item.name() == null ? "" : CatalogViews.plain(item.name().resolve());
    return new RecipeView.Item(new IconRef(item.material().toString(), look, null, null), name, "", item.count(), List.of());
  }
}

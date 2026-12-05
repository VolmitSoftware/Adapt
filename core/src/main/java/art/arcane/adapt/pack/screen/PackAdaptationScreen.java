package art.arcane.adapt.pack.screen;

import art.arcane.adapt.client.theme.SkillInk;
import art.arcane.adapt.client.theme.ToneRule;
import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.view.AdaptationView;
import art.arcane.adapt.client.view.CatalogIndex;
import art.arcane.adapt.client.view.KeptView;
import art.arcane.adapt.client.view.LearnRules;
import art.arcane.adapt.client.view.MasterworkGroupView;
import art.arcane.adapt.client.view.PreferenceChoiceView;
import art.arcane.adapt.client.view.PreferenceOwner;
import art.arcane.adapt.client.view.PreferenceView;
import art.arcane.adapt.client.view.RecipeCells;
import art.arcane.adapt.client.view.RecipeCycle;
import art.arcane.adapt.client.view.RecipeView;
import art.arcane.adapt.client.view.SkillView;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.MarkupPort;
import art.arcane.adapt.localization.catalog.GuiMessages;
import art.arcane.adapt.localization.catalog.MasterworkMessages;
import art.arcane.adapt.pack.layout.BarSpec;
import art.arcane.adapt.pack.layout.PackArt;
import art.arcane.adapt.pack.layout.TextSpec;
import art.arcane.adapt.pack.text.LegacyText;
import art.arcane.adapt.pack.surface.PackSlot;
import art.arcane.adapt.pack.surface.SlotCycle;
import art.arcane.adapt.pack.surface.SlotLook;
import art.arcane.adapt.pack.text.Placement;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuIcon;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;

/**
 * An adaptation's page for pack viewers, in its skill's kit, as Levels, Recipes and Settings tabs. Levels: identity,
 * one pip per level (a click makes that level the target), description, the target level's stats, Learn up to the
 * target (armed, then confirmed, when learning is permanent) and Unlearn (on the first click). Recipes: the picked
 * recipe group drawn in its kind's form, turning through its recipes and the choices of its slots, a lock beside it while
 * the viewer's level unlocks none of it, and one pick slot per group when there are several. Settings: one row per preference with its control (next or previous choice, a
 * switch for on and off, a lock when it cannot change) and Reset (armed, then confirmed).
 */
final class PackAdaptationScreen {
  static final String SCREEN = "adaptation";
  static final String LEVELS = "levels";
  static final String RECIPES = "recipes";
  static final String SETTINGS = "settings";
  static final String PREF_RULE = "pref.rule";
  static final String PREF_ROWS = "pref.rows";
  /** The foot label between back and the tabs: the level picked on Levels, the recipe count on Recipes. */
  static final String FOOT_COUNT = "foot.count";
  static final String LEARN = "learn";
  static final String UNLEARN = "unlearn";
  static final String RESET = "pref.reset";
  private static final Id AIR = Id.minecraft("air");

  private PackAdaptationScreen() {
  }

  static PackPage render(PackFrame frame) {
    PackViewer state = frame.state();
    CatalogIndex catalog = frame.catalog();
    AdaptationView adaptation = catalog.adaptation(catalog.page(frame.player(), state.adaptationId));
    SkillView skill = adaptation == null ? null : catalog.skill(adaptation.skillId());
    if (skill == null || !catalog.shows(frame.player(), adaptation)) {
      return null;
    }
    PackScreens screens = frame.screens();
    PlayerRef viewer = frame.viewer();
    List<List<RecipeView>> recipes = new ArrayList<>();
    for (String page : catalog.recipePages(adaptation)) {
      recipes.addAll(groups(screens.views().recipes(viewer, page)));
    }
    List<AdaptationView> members = catalog.configurableMembers(adaptation);
    AdaptationView member = members.stream().filter((AdaptationView each) -> each.id().equals(state.member)).findFirst().orElse(null);
    List<String> tabs = new ArrayList<>(List.of(LEVELS));
    if (!recipes.isEmpty()) {
      tabs.add(RECIPES);
    }
    if ((!adaptation.preferences().isEmpty() || !members.isEmpty()) && frame.player().access().preferences()) {
      tabs.add(SETTINGS);
    }
    String tab = tabs.get(Math.min(state.tab, tabs.size() - 1));
    List<String> crumbs = new ArrayList<>(List.of(PackSkillsScreen.name(frame, skill), adaptation.name()));
    if (tab.equals(SETTINGS) && member != null) {
      crumbs.add(member.name());
    }
    PageBuilder page = frame.page(SCREEN + "." + tab, skill.id(), 0, crumbs);
    frame.stats(page, skill.id());
    int leaf = 0;
    int leaves = 1;
    switch (tab) {
      case RECIPES -> recipes(frame, page, skill, adaptation, recipes);
      case SETTINGS -> {
        int rows = page.layout().slots(PREF_ROWS).size();
        AdaptationView owner = member != null ? member : adaptation;
        leaves = settingsLeaves(members.isEmpty() || member != null ? owner.preferences().size() : members.size(), rows);
        leaf = Math.min(state.page, leaves - 1);
        if (members.isEmpty() || member != null) {
          settings(frame, page, owner, leaf);
        } else {
          members(frame, page, skill, members, leaf);
        }
      }
      default -> levels(frame, page, skill, adaptation);
    }
    if (tab.equals(SETTINGS) && member != null) {
      page.foot((MenuClick click) -> screens.member(viewer, ""), leaf, leaves, (int target) -> screens.page(viewer, target),
          foot(screens, viewer, tabs, tab));
      return page.build();
    }
    page.foot((MenuClick click) -> screens.back(viewer, new Route.Skill(skill.id())), leaf, leaves,
        (int target) -> screens.page(viewer, target), foot(screens, viewer, tabs, tab));
    return page.build();
  }

  private static List<PageBuilder.Tab> foot(PackScreens screens, PlayerRef viewer, List<String> tabs, String tab) {
    List<PageBuilder.Tab> foot = new ArrayList<>();
    if (tabs.size() > 1) {
      for (int index = 0; index < tabs.size(); index++) {
        int target = index;
        foot.add(new PageBuilder.Tab(tabs.get(index), tabName(tabs.get(index)), tabs.get(index).equals(tab),
            (MenuClick click) -> screens.tab(viewer, target)));
      }
    }
    return foot;
  }

  /** A group page's Settings list: one row per member with preferences, its name and icon, opening its settings. */
  private static void members(PackFrame frame, PageBuilder page, SkillView skill, List<AdaptationView> members, int leaf) {
    PackScreens screens = frame.screens();
    PlayerRef viewer = frame.viewer();
    List<PackSlot> rows = page.layout().slots(PREF_ROWS);
    List<AdaptationView> shown = members.subList(Math.min(members.size(), leaf * rows.size()),
        Math.min(members.size(), (leaf + 1) * rows.size()));
    for (int row = 0; row < shown.size(); row++) {
      AdaptationView member = shown.get(row);
      PackSlot control = rows.get(row);
      int x = page.resources().layout().grid().x(control);
      int y = page.resources().layout().grid().y(control);
      String name = PackLabels.coloured(SkillInk.of(skill.color()), member.name());
      page.name(page.layout().text("pref.label.single").moved(x, y), name);
      if (row < shown.size() - 1) {
        BarSpec rule = page.layout().bar(PREF_RULE);
        page.rule(rule == null ? null : rule.moved(x, y));
      }
      page.put(control, PageBuilder.icon(member.icon(), name, List.of()), (MenuClick click) -> screens.member(viewer, member.id()),
          page.resources().icon(member.icon(), page.kit(), CatalogIndex.level(frame.player(), member.id()) == 0));
    }
  }

  private static String tabName(String tab) {
    return AdaptLanguage.text(switch (tab) {
      case RECIPES -> GuiMessages.PACK_RECIPES;
      case SETTINGS -> GuiMessages.PACK_SETTINGS;
      default -> GuiMessages.LEVELS;
    });
  }

  /** The level the page previews and Learn goes to: the picked pip, else the next level, else the current one. */
  static int target(PackFrame frame, AdaptationView adaptation, int level) {
    int picked = frame.state().pickedLevel;
    if (picked > 0 && picked <= adaptation.maxLevel()) {
      return picked;
    }
    return level < adaptation.maxLevel() ? level + 1 : level;
  }

  private static void levels(PackFrame frame, PageBuilder page, SkillView skill, AdaptationView adaptation) {
    PackScreens screens = frame.screens();
    PlayerRef viewer = frame.viewer();
    CatalogIndex catalog = frame.catalog();
    KeptView kept = PackSkillScreen.kept(frame, adaptation.id());
    int floor = LearnRules.floor(kept);
    int level = Math.max(floor, CatalogIndex.level(frame.player(), adaptation.id()));
    int target = target(frame, adaptation, level);
    boolean grouped = catalog.masterworkGroup(adaptation.id()) != null;
    int ink = SkillInk.of(skill.color());
    String rest = description(page, adaptation.description());
    String shown = rest.isEmpty() ? adaptation.description() : rest;
    List<String> iconLore = new ArrayList<>(shown.isEmpty() ? List.of() : PackLabels.described(shown));
    iconLore.addAll(PackLabels.usage(screens.views().usage(viewer, adaptation.id())));
    page.put(page.layout().slot("icon"), PageBuilder.icon(adaptation.icon(), PackLabels.coloured(SkillInk.of(skill.color()), adaptation.name()),
        iconLore), null, page.resources().icon(adaptation.icon(), page.kit(), level == 0));
    page.name("name", PackLabels.coloured(SkillInk.of(skill.color()), adaptation.name()));
    page.name("state", level > 0 ? AdaptLanguage.text(GuiMessages.PACK_LEVEL_OF, trusted("level", PackLabels.roman(level)),
        trusted("maximum", PackLabels.roman(adaptation.maxLevel()))) : AdaptLanguage.text(GuiMessages.PACK_NOT_LEARNED));
    List<PackSlot> pips = page.layout().slots("pips");
    int boosted = PackSkillScreen.boosted(frame, skill, level, adaptation.maxLevel());
    for (int index = 0; index < pips.size() && index < adaptation.maxLevel(); index++) {
      int pip = index + 1;
      boolean bonus = pip > level && pip <= boosted;
      String look = bonus ? PackArt.PIP_LEARNED : pip <= floor ? "kept" : pip <= level ? (target < level && pip > target ? "remove" : PackArt.PIP_LEARNED)
          : pip <= target ? "target" : "empty";
      List<String> lore = new ArrayList<>();
      if (bonus) {
        lore.add(PackLabels.coloured(PackLabels.GOLD_INK, AdaptLanguage.text(MasterworkMessages.MASTERWORKED)));
      }
      for (String stat : adaptation.statLines().get(index)) {
        lore.add(statLore(grouped, ink, stat));
      }
      lore.addAll(pip > level
          ? PackLabels.next(catalog, LearnRules.learn(catalog, frame.player(), adaptation, pip, kept))
          : PackLabels.unlearn(adaptation, LearnRules.unlearn(catalog, frame.player(), adaptation, pip - 1, kept)));
      SlotLook pipLook = page.resources().item(pip == target ? PackArt.pipRing(look, pip) : PackArt.pip(look, pip), page.kit());
      if (look.equals(PackArt.PIP_LEARNED)) {
        int fill = bonus ? PackArt.MASTERWORK_GOLD : SkillInk.of(skill.color());
        pipLook = pipLook.withModelData(List.of(), List.of(), List.of(ToneRule.toned(fill)));
      }
      page.put(pips.get(index), PageBuilder.named(PackLabels.coloured(SkillInk.of(skill.color()),
              AdaptLanguage.text(GuiMessages.PACK_LEVEL, trusted("level", PackLabels.roman(pip)))), lore),
          (MenuClick click) -> screens.pick(viewer, pip), pipLook);
    }
    List<String> unshown = adaptation.maxLevel() > 0
        ? stats(page, adaptation.statLines().get(Math.max(1, target) - 1), grouped ? ink : -1) : List.of();
    if (level < adaptation.maxLevel()) {
      int learnTo = Math.max(target, level + 1);
      LearnRules.LearnCheck check = LearnRules.learn(catalog, frame.player(), adaptation, learnTo, kept);
      boolean armed = frame.state().armed(LEARN, screens.now());
      String label = armed ? AdaptLanguage.text(GuiMessages.PACK_CONFIRM_LEARN)
          : AdaptLanguage.text(GuiMessages.PACK_LEARN, trusted("level", PackLabels.roman(learnTo)));
      page.name("learn", armed ? AdaptLanguage.text(GuiMessages.CONFIRM) : label);
      TextSpec cost = page.layout().text("learn.cost");
      Placement costPlaced = page.text(cost, String.valueOf(check.knowledgeCost()));
      PackSlot learn = page.layout().slot("learn");
      if (cost != null && learn != null && costPlaced.width() > 0) {
        page.paint(PackArt.knowledgeMark(page.resources().layout().grid().y(learn)), cost.x() + costPlaced.width() + 1);
      }
      PackSlot slot = page.layout().slot(LEARN);
      boolean confirms = confirmsLearn(frame, adaptation);
      List<String> learnLore = new ArrayList<>(PackLabels.next(catalog, check));
      for (String stat : unshown) {
        learnLore.add(statLore(grouped, ink, stat));
      }
      page.button(LEARN, PackArt.BUTTON_PRIMARY, PageBuilder.named(label, learnLore), (MenuClick click) -> {
        if (check.allowed() && confirms) {
          screens.armed(viewer, LEARN, slot, GuiMessages.PACK_CONFIRM_LEARN, () -> change(frame, adaptation, kept, learnTo));
        } else {
          change(frame, adaptation, kept, learnTo);
        }
      }, armed, confirms ? PackMutateScreen.SEAL_COOLDOWN : null);
    }
    if (level > floor) {
      int unlearnTo = target < level ? target : level - 1;
      LearnRules.UnlearnCheck check = LearnRules.unlearn(catalog, frame.player(), adaptation, unlearnTo, kept);
      String label = AdaptLanguage.text(GuiMessages.PACK_UNLEARN);
      page.name(UNLEARN, label);
      page.button(UNLEARN, PackArt.BUTTON_DESTRUCTIVE, PageBuilder.named(label, PackLabels.unlearn(adaptation, check)),
          (MenuClick click) -> {
            if (check.allowed()) {
              change(frame, adaptation, kept, unlearnTo);
            } else {
              screens.refuse(viewer, PackLabels.refusal(adaptation, check));
            }
          }, false, null);
    }
    TextSpec targetSpec = page.layout().text(FOOT_COUNT);
    page.text(targetSpec == null ? null : targetSpec.coloured(SkillInk.of(skill.color())),
        AdaptLanguage.text(GuiMessages.PACK_LEVEL, trusted("level", PackLabels.roman(target))));
  }

  /** True when learning {@code adaptation} cannot be undone, so a learn waits for a confirming click. */
  static boolean confirmsLearn(PackFrame frame, AdaptationView adaptation) {
    return adaptation.permanent() && !CatalogIndex.access(frame.player()).debug();
  }

  /**
   * The description wrapped inside its label. One longer than the label shows as many whole lines as fit, ending at the
   * last sentence that ends inside them when there is one, else at the last whole word, with no dots; the rest is
   * returned for the icon's tooltip (empty when it all fits).
   */
  static String description(PageBuilder page, String description) {
    TextSpec spec = page.layout().text("description");
    if (spec == null || description.isEmpty()) {
      return "";
    }
    String plain = LegacyText.plain(MarkupPort.current().legacy(description)).replaceAll("\\s+", " ").trim();
    List<String> lines = page.resources().metrics().wrapWords(plain, spec.width());
    if (lines.size() <= spec.lines()) {
      page.text(spec, description);
      return "";
    }
    String visible = String.join(" ", lines.subList(0, spec.lines()));
    int sentence = sentenceEnd(visible);
    if (sentence > 0) {
      visible = visible.substring(0, sentence);
    }
    page.text(spec, visible);
    return plain.substring(Math.min(plain.length(), visible.length())).trim();
  }

  /** The index just past the last sentence end ({@code .}, {@code !} or {@code ?} before a space) in {@code text}, or 0. */
  static int sentenceEnd(String text) {
    for (int index = text.length() - 2; index > 0; index--) {
      char c = text.charAt(index);
      if ((c == '.' || c == '!' || c == '?') && text.charAt(index + 1) == ' ') {
        return index + 1;
      }
    }
    return 0;
  }

  /** Whether {@code line} of a masterwork group's stats is a member's heading. */
  private static boolean heading(String line) {
    return MasterworkGroupView.heading(LegacyText.plain(MarkupPort.current().legacy(line)));
  }

  /** A stat as a tooltip line: green, or in {@code ink} when it is a member's heading on a {@code grouped} page. */
  private static String statLore(boolean grouped, int ink, String stat) {
    return grouped && heading(stat) ? PackLabels.coloured(ink, stat) : PackLabels.GREEN + PackLabels.stat(stat);
  }

  /**
   * The stat lines, each wrapped onto as many lines as it needs while the label has lines left; the stats that do not
   * fit are returned whole for the Learn tooltip. With {@code headingInk} not negative the lines are a masterwork
   * group's, and each member's heading is set in that colour.
   */
  static List<String> stats(PageBuilder page, List<String> lines, int headingInk) {
    TextSpec stats = page.layout().text("stats");
    List<String> unshown = new ArrayList<>();
    int used = 0;
    for (String line : lines) {
      String text = headingInk >= 0 && heading(line) ? PackLabels.coloured(headingInk, line) : PackLabels.stat(line);
      if (stats == null || !unshown.isEmpty() || used >= stats.lines()) {
        unshown.add(line);
        continue;
      }
      TextSpec rest = new TextSpec(stats.x(), stats.y() + (used * stats.pitch(page.resources().metrics().lineHeight())), stats.width(),
          stats.align(), stats.colour(), stats.lines() - used, stats.pitch());
      String plain = LegacyText.plain(MarkupPort.current().legacy(text));
      int needed = page.resources().metrics().wrapWords(plain, rest.width()).size();
      if (used + needed > stats.lines()) {
        unshown.add(line);
        continue;
      }
      page.text(new TextSpec(rest.x(), rest.y(), rest.width(), rest.align(), rest.colour(), needed, rest.pitch()), text);
      used += needed;
    }
    return unshown;
  }

  /** Learns or unlearns to {@code target} when the rules allow it, else says why not. */
  static void change(PackFrame frame, AdaptationView adaptation, KeptView kept, int target) {
    PackScreens screens = frame.screens();
    PlayerRef viewer = frame.viewer();
    int level = Math.max(LearnRules.floor(kept), CatalogIndex.level(frame.player(), adaptation.id()));
    if (target > level) {
      LearnRules.LearnCheck check = LearnRules.learn(frame.catalog(), frame.player(), adaptation, target, kept);
      if (check.allowed()) {
        screens.learn(viewer, adaptation.id(), check.to());
      } else {
        screens.refuse(viewer, PackLabels.refusal(frame.catalog(), check));
      }
      return;
    }
    LearnRules.UnlearnCheck check = LearnRules.unlearn(frame.catalog(), frame.player(), adaptation, target, kept);
    if (check.allowed()) {
      screens.unlearn(viewer, adaptation.id(), check.to());
    } else {
      screens.refuse(viewer, PackLabels.refusal(adaptation, check));
    }
  }

  private static void recipes(PackFrame frame, PageBuilder page, SkillView skill, AdaptationView adaptation,
                              List<List<RecipeView>> groups) {
    PackScreens screens = frame.screens();
    PlayerRef viewer = frame.viewer();
    int level = CatalogIndex.level(frame.player(), adaptation.id());
    int picked = Math.min(frame.state().recipe, groups.size() - 1);
    List<RecipeView> group = groups.get(picked);
    int locked = lockedAt(group, level);
    page.text("recipe.name", PackLabels.coloured(locked > 0 ? PackLabels.FAINT : SkillInk.of(skill.color()), name(group.get(0).result())));
    recipe(page, page.layout().slots("recipe.grid"), page.layout().slot("recipe.result"), page.layout().slot("recipe.station"), group,
        level);
    if (locked > 0) {
      page.put(page.layout().slot("recipe.lock"), PageBuilder.named(name(group.get(0).result()), List.of(unlocksAt(locked))), null,
          page.resources().item(PackArt.LOCK_OFF, page.kit()));
    }
    List<PackSlot> picks = groups.size() > 1 ? page.layout().slots("recipe.pick") : List.of();
    if (picked < picks.size()) {
      page.face(PackArt.TILE_SELECTED, picks.get(picked));
    }
    for (int index = 0; index < picks.size() && index < groups.size(); index++) {
      RecipeView first = groups.get(index).get(0);
      int choice = index;
      MenuIcon icon = PageBuilder.icon(first.result().icon(), name(first.result()), List.of(unlocksAt(first.requiredLevel())));
      page.put(picks.get(index), icon, (MenuClick click) -> screens.recipe(viewer, choice),
          page.resources().icon(first.result().icon(), page.kit(), index != picked));
    }
    if (groups.size() > 1) {
      page.text(FOOT_COUNT, AdaptLanguage.text(GuiMessages.PACK_RECIPE_COUNT, trusted("count", groups.size())));
    }
  }

  /** The lowest level {@code group} needs when {@code level} unlocks none of its recipes, else 0. */
  static int lockedAt(List<RecipeView> group, int level) {
    int lowest = 0;
    for (RecipeView recipe : group) {
      if (recipe.requiredLevel() <= level) {
        return 0;
      }
      lowest = lowest == 0 ? recipe.requiredLevel() : Math.min(lowest, recipe.requiredLevel());
    }
    return lowest;
  }

  private static String unlocksAt(int level) {
    return PackLabels.GREY + AdaptLanguage.text(GuiMessages.PACK_UNLOCKS_AT, trusted("level", level));
  }

  /**
   * One recipe group on the page in its kind's form (see {@link RecipeCells}): tiles under the grid slots the form uses,
   * the station block bare at {@code station}, the selected tile and the arrow at {@code result}, and the inputs and
   * result as real items, turning as {@link RecipeCycle} says every {@link RecipeView.Item#CYCLE_TICKS} ticks. A recipe
   * {@code level} does not unlock says what level does in every tooltip.
   */
  static void recipe(PageBuilder page, List<PackSlot> grid, PackSlot result, PackSlot station, List<RecipeView> group, int level) {
    Set<Integer> tiles = new TreeSet<>();
    for (RecipeView recipe : group) {
      tiles.addAll(RecipeCells.tiles(recipe));
    }
    for (int tile : tiles) {
      if (tile < grid.size()) {
        page.face(PackArt.TILE, grid.get(tile));
      }
    }
    page.face(PackArt.TILE_SELECTED, result);
    if (result != null) {
      page.paint(PackArt.arrow(page.resources().layout().grid().y(result)), page.resources().layout().grid().x(result));
    }
    for (int cell = 0; cell < grid.size(); cell++) {
      int at = cell;
      place(page, grid.get(cell), group, (RecipeView recipe) -> RecipeCells.at(recipe, at), level);
    }
    place(page, station, group, RecipeCells::station, level);
    place(page, result, group, RecipeView::result, level);
  }

  private static void place(PageBuilder page, PackSlot slot, List<RecipeView> group, Function<RecipeView, RecipeView.Item> pick,
                            int level) {
    List<MenuIcon> frames = new ArrayList<>();
    for (RecipeCycle.Frame frame : RecipeCycle.frames(group, pick)) {
      int needs = frame.recipe().requiredLevel();
      frames.add(item(frame.item(), needs > level ? List.of(unlocksAt(needs)) : List.of()));
    }
    show(page, slot, frames);
  }

  /** {@code item} as a real item at {@code slot}, turning through its choices. */
  static void put(PageBuilder page, PackSlot slot, RecipeView.Item item) {
    List<MenuIcon> frames = new ArrayList<>();
    for (RecipeView.Item choice : item.choices()) {
      frames.add(item(choice));
    }
    show(page, slot, frames);
  }

  private static void show(PageBuilder page, PackSlot slot, List<MenuIcon> frames) {
    if (slot == null || frames.stream().allMatch((MenuIcon icon) -> icon.type().equals(AIR))) {
      return;
    }
    page.put(slot, frames.get(0), null, null);
    if (frames.stream().distinct().count() > 1) {
      page.cycle(new SlotCycle(slot, RecipeView.Item.CYCLE_TICKS, frames));
    }
  }

  static MenuIcon item(RecipeView.Item item) {
    return item(item, List.of());
  }

  private static MenuIcon item(RecipeView.Item item, List<String> lore) {
    if (item.empty()) {
      return MenuIcon.of(AIR, null, List.of());
    }
    return PageBuilder.stack(item.icon(), item.name().isEmpty() ? null : item.name(), lore, item.count());
  }

  /** The item's own name, else its item id's name in words ({@code minecraft:cobweb} is "Cobweb"). */
  static String name(RecipeView.Item item) {
    if (!item.name().isEmpty()) {
      return item.name();
    }
    String words = PackLabels.itemWords(item.icon().itemId());
    return words == null ? AdaptLanguage.text(GuiMessages.PACK_RECIPES) : words;
  }

  /** Recipes in page order, those sharing a group together. */
  static List<List<RecipeView>> groups(List<RecipeView> recipes) {
    Map<String, List<RecipeView>> grouped = new LinkedHashMap<>();
    int loose = 0;
    for (RecipeView recipe : recipes) {
      String key = recipe.group().isEmpty() ? "#" + loose++ : recipe.group();
      grouped.computeIfAbsent(key, (String ignored) -> new ArrayList<>()).add(recipe);
    }
    return new ArrayList<>(grouped.values());
  }

  /** How many leaves the Settings tab needs for {@code preferences} controls at {@code rows} per leaf. */
  static int settingsLeaves(int preferences, int rows) {
    return rows <= 0 ? 1 : Math.max(1, (preferences + rows - 1) / rows);
  }

  private static void settings(PackFrame frame, PageBuilder page, AdaptationView adaptation, int leaf) {
    PackScreens screens = frame.screens();
    PlayerRef viewer = frame.viewer();
    int level = CatalogIndex.level(frame.player(), adaptation.id());
    List<PackSlot> rows = page.layout().slots(PREF_ROWS);
    List<PreferenceView> shown = adaptation.preferences().subList(Math.min(adaptation.preferences().size(), leaf * rows.size()),
        Math.min(adaptation.preferences().size(), (leaf + 1) * rows.size()));
    for (int row = 0; row < shown.size(); row++) {
      PreferenceView preference = shown.get(row);
      String current = CatalogIndex.preference(frame.player(), PreferenceOwner.ADAPTATION, adaptation.id(), preference);
      PackSlot control = rows.get(row);
      int x = page.resources().layout().grid().x(control);
      int y = page.resources().layout().grid().y(control);
      String refusal = refusal(preference, level);
      boolean toggle = toggle(preference);
      TextSpec labelSpec = page.layout().text("pref.label");
      boolean valued = !toggle && labelSpec != null
          && page.resources().metrics().fits(LegacyText.plain(MarkupPort.current().legacy(preference.label())), labelSpec.width());
      page.name(page.layout().text(valued ? "pref.label" : "pref.label.single").moved(x, y),
          PackLabels.coloured(refusal == null ? PackLabels.INK : PackLabels.FAINT, preference.label()));
      if (valued) {
        page.name(page.layout().text("pref.value").moved(x, y), label(preference, current));
      }
      if (row < shown.size() - 1) {
        BarSpec rule = page.layout().bar(PREF_RULE);
        page.rule(rule == null ? null : rule.moved(x, y));
      }
      if (refusal != null) {
        page.put(control, PageBuilder.named(preference.label(), List.of(PackLabels.GREY + refusal)), null,
            page.resources().item(PackArt.LOCK_OFF, page.kit()));
        continue;
      }
      if (toggle) {
        boolean on = PackSkillScreen.ON.equals(current);
        page.put(control, PageBuilder.named(preference.label(), List.of(PackLabels.GREY + label(preference, current))),
            (MenuClick click) -> screens.preference(viewer, PreferenceOwner.ADAPTATION, adaptation.id(), preference.id(),
                on ? PackSkillScreen.OFF : PackSkillScreen.ON), page.resources().item(on ? PackArt.CHECK_ON : PackArt.CHECK, page.kit()));
        continue;
      }
      List<String> lore = new ArrayList<>();
      for (PreferenceChoiceView choice : preference.choices()) {
        boolean chosen = choice.value().equals(current);
        boolean open = choice.minimumLevel() <= level;
        lore.add(PackLabels.coloured(chosen ? PackLabels.BLUE : PackLabels.MUTED,
            (chosen ? "> " : "  ") + choice.label() + (open ? "" : " (" + AdaptLanguage.text(GuiMessages.PACK_LV,
                trusted("level", choice.minimumLevel())) + ")")));
      }
      page.put(control, PageBuilder.named(preference.label(), lore), (MenuClick click) -> {
        String next = step(preference, current, level, click.kind() == ClickKind.RIGHT ? -1 : 1);
        if (next != null) {
          screens.preference(viewer, PreferenceOwner.ADAPTATION, adaptation.id(), preference.id(), next);
        }
      }, page.resources().item(PackArt.NEXT, page.kit()));
    }
    boolean armed = frame.state().armed(RESET, screens.now());
    String label = AdaptLanguage.text(armed ? GuiMessages.PACK_CONFIRM_RESET : GuiMessages.PACK_RESET);
    page.text(RESET, label);
    PackSlot slot = page.layout().slot(RESET);
    page.button(RESET, PackArt.BUTTON, PageBuilder.named(AdaptLanguage.text(armed ? GuiMessages.PACK_CONFIRM_RESET : GuiMessages.PREFERENCE_RESET)),
        (MenuClick click) -> screens.armed(viewer, RESET, slot, GuiMessages.PACK_CONFIRM_RESET,
            () -> screens.reset(viewer, PreferenceOwner.ADAPTATION, adaptation.id())),
        armed, PackMutateScreen.SEAL_COOLDOWN);
  }

  /** A preference of exactly the choices on and off shows as a switch. */
  static boolean toggle(PreferenceView preference) {
    return preference.choices().size() == 2 && preference.choices().stream()
        .allMatch((PreferenceChoiceView choice) -> choice.value().equals(PackSkillScreen.ON)
            || choice.value().equals(PackSkillScreen.OFF));
  }

  /** The next choice the player may pick, {@code direction} steps on and wrapping, or null when there is none. */
  static String step(PreferenceView preference, String current, int level, int direction) {
    List<PreferenceChoiceView> choices = preference.choices();
    int at = 0;
    for (int index = 0; index < choices.size(); index++) {
      if (choices.get(index).value().equals(current)) {
        at = index;
      }
    }
    for (int moved = 1; moved < choices.size(); moved++) {
      PreferenceChoiceView choice = choices.get(Math.floorMod(at + (direction * moved), choices.size()));
      if (choice.minimumLevel() <= level) {
        return choice.value();
      }
    }
    return null;
  }

  /** Why the preference cannot change now, or null when it can. */
  static String refusal(PreferenceView preference, int level) {
    if (!preference.playerEditable()) {
      return AdaptLanguage.text(GuiMessages.PREFERENCE_SERVER_CONTROLLED);
    }
    if (level <= 0) {
      return AdaptLanguage.text(GuiMessages.PREFERENCE_LEARN_FIRST);
    }
    return null;
  }

  private static String label(PreferenceView preference, String value) {
    for (PreferenceChoiceView choice : preference.choices()) {
      if (choice.value().equals(value)) {
        return choice.label();
      }
    }
    return value;
  }
}

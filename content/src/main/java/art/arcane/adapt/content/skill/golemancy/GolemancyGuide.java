package art.arcane.adapt.content.skill.golemancy;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.GuideBlock;
import art.arcane.adapt.api.content.GuideItem;
import art.arcane.adapt.api.content.GuidePage;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.golemancy.GolemAnimusBinding;
import art.arcane.adapt.content.adaptation.golemancy.GolemGathererCore;
import art.arcane.adapt.content.adaptation.golemancy.GolemGuardianCore;
import art.arcane.adapt.content.adaptation.golemancy.GolemMasterwork;
import art.arcane.adapt.content.adaptation.golemancy.GolemMending;
import art.arcane.adapt.content.adaptation.golemancy.GolemNodeWeaving;
import art.arcane.adapt.content.adaptation.golemancy.GolemRunicAugments;
import art.arcane.adapt.content.adaptation.golemancy.GolemSorterCore;
import art.arcane.adapt.content.adaptation.golemancy.GolemStasis;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemFit;
import art.arcane.adapt.content.golem.GolemMastery;
import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.GolemRuneType;
import art.arcane.adapt.content.golem.GolemRunes;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.content.golem.item.GolemItemKind;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.golem.plinth.Infusion;
import art.arcane.adapt.content.golem.plinth.PlinthSettings;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The Golemancy pages of the skill guide: getting started, work and nodes, runes, then one page per item. Item pages
 * take their recipe, unlock level and fits from the rules that craft and accept the item, so they follow the config.
 */
public final class GolemancyGuide {
  private static final String KEY = "adapt.golemancy.guide.";
  private static final Id PUMPKIN = Id.minecraft("carved_pumpkin");
  private static final Id LODESTONE = Id.minecraft("lodestone");

  private GolemancyGuide() {
  }

  public static List<GuidePage> pages(Skill<?> skill) {
    Map<Id, Unlock> recipes = recipeUnlocks(skill);
    List<Infusion> infusions = GolemancyRuntime.plinthSettings().recipes().infusions();
    List<GuidePage> pages = new ArrayList<>();
    start(pages);
    work(pages);
    runes(pages, skill, infusions);
    items(pages, skill, recipes, infusions);
    return pages;
  }

  private static void start(List<GuidePage> pages) {
    Text section = text("section.start");
    pages.add(GuidePage.builder("build", section, text("build.title"), GuideItem.of(PUMPKIN))
        .line(text("build.line"))
        .step(text("build.snow"), List.of(GuideItem.of(Id.minecraft("snow_block")).times(2), GuideItem.of(PUMPKIN)),
            GolemItems.guideGolem(GolemBody.FROST))
        .step(text("build.iron"), List.of(GuideItem.of(Id.minecraft("iron_block")).times(4), GuideItem.of(PUMPKIN)),
            GolemItems.guideGolem(GolemBody.IRON))
        .step(text("build.copper"), List.of(GuideItem.of(Id.minecraft("copper_block")), GuideItem.of(PUMPKIN)),
            GolemItems.guideGolem(GolemBody.COPPER))
        .line(text("build.bone"))
        .build());
    GuideItem blank = GolemItems.guideItem(GolemItemKind.BLANK_CORE);
    pages.add(GuidePage.builder("bind", section, text("bind.title"), blank)
        .unlockedBy(GolemAnimusBinding.ID, 1)
        .step(text("bind.core"), List.of(), blank)
        .step(text("bind.frame"), List.of(golem(GolemBody.COPPER), golem(GolemBody.IRON), golem(GolemBody.BONE)), null)
        .step(text("bind.ritual"), List.of(blank), golem(GolemBody.FROST))
        .line(text("bind.tithe"))
        .line(text("bind.example"))
        .build());
    GuideItem crook = GolemItems.guideItem(GolemItemKind.CROOK);
    pages.add(GuidePage.builder("crook-use", section, text("crook.title"), crook)
        .unlockedBy(GolemAnimusBinding.ID, 1)
        .line(text("crook.window"))
        .line(text("crook.roster"))
        .line(text("crook.node"))
        .line(text("crook.channel"))
        .line(text("crook.remove"))
        .line(text("crook.signal"))
        .build());
    GuideItem gatherer = GolemItems.guideCore(GolemCoreType.GATHERER);
    List<GuideItem> roles = new ArrayList<>();
    for (GolemCoreType role : GolemCoreType.values()) {
      if (role != GolemCoreType.BLANK) {
        roles.add(GolemItems.guideCore(role));
      }
    }
    pages.add(GuidePage.builder("role", section, text("role.title"), gatherer)
        .unlockedBy(GolemAnimusBinding.ID, 1)
        .line(text("role.line"))
        .step(text("role.learn"), List.of(blank), gatherer)
        .step(text("role.bind"), List.of(gatherer), golem(GolemBody.COPPER))
        .line(text("role.change"))
        .row(text("role.roles"), roles)
        .build());
    pages.add(GuidePage.builder("care", section, text("care.title"), GuideItem.of(Id.minecraft("iron_ingot")))
        .unlockedBy(GolemMending.ID, 1)
        .line(text("care.line"))
        .row(text("care.iron"), List.of(GuideItem.of(Id.minecraft("iron_ingot")), golem(GolemBody.IRON)))
        .row(text("care.copper"), List.of(GuideItem.of(Id.minecraft("copper_ingot")), golem(GolemBody.COPPER)))
        .row(text("care.frost"), List.of(GuideItem.of(Id.minecraft("snow_block")), golem(GolemBody.FROST)))
        .row(text("care.bone"), List.of(GuideItem.of(Id.minecraft("bone_meal")), golem(GolemBody.BONE)))
        .build());
    pages.add(GuidePage.builder("pack", section, text("pack.title"), GolemItems.guideGolem(GolemBody.IRON))
        .unlockedBy(GolemStasis.ID, 1)
        .step(text("pack.pack"), List.of(crook, golem(GolemBody.IRON)), GolemItems.guideGolem(GolemBody.IRON))
        .step(text("pack.wake"), List.of(GolemItems.guideGolem(GolemBody.IRON)), golem(GolemBody.IRON))
        .line(text("pack.keeps"))
        .build());
  }

  private static void work(List<GuidePage> pages) {
    Text section = text("section.work");
    GuideItem crook = GolemItems.guideItem(GolemItemKind.CROOK);
    GuideItem blankNode = GolemItems.guideItem(GolemItemKind.BLANK_NODE);
    GuideItem collection = node(NodeType.COLLECTION);
    GuideItem deposit = node(NodeType.DEPOSIT);
    GuideItem chest = GuideItem.of(Id.minecraft("chest"));
    pages.add(GuidePage.builder("nodes", section, text("nodes.title"), blankNode)
        .unlockedBy(GolemNodeWeaving.ID, 1)
        .line(text("nodes.line"))
        .step(text("nodes.craft"), List.of(blankNode), collection)
        .step(text("nodes.place"), List.of(collection), null)
        .step(text("nodes.edit"), List.of(crook), null)
        .line(text("nodes.containers"))
        .build());
    pages.add(GuidePage.builder("channels", section, text("channels.title"), GuideItem.of(Id.minecraft("orange_dye")))
        .unlockedBy(GolemNodeWeaving.ID, 1)
        .line(text("channels.none"))
        .line(text("channels.colour"))
        .step(text("channels.golem"), List.of(crook), null)
        .step(text("channels.node"), List.of(GuideItem.of(Id.minecraft("orange_dye")), crook), null)
        .line(text("channels.order"))
        .build());
    GuideItem gatherer = GolemItems.guideCore(GolemCoreType.GATHERER);
    pages.add(GuidePage.builder("gather", section, text("gather.title"), collection)
        .unlockedBy(GolemGathererCore.ID, 1)
        .step(text("gather.bind"), List.of(gatherer), golem(GolemBody.IRON))
        .step(text("gather.area"), List.of(collection, crook), null)
        .step(text("gather.chest"), List.of(deposit, chest), null)
        .step(text("gather.channel"), List.of(crook), null)
        .line(text("gather.result"))
        .build());
    GuideItem sorter = GolemItems.guideCore(GolemCoreType.SORTER);
    pages.add(GuidePage.builder("sort", section, text("sort.title"), node(NodeType.FILTER))
        .unlockedBy(GolemSorterCore.ID, 1)
        .step(text("sort.bind"), List.of(sorter), golem(GolemBody.COPPER))
        .step(text("sort.input"), List.of(node(NodeType.INPUT), chest), null)
        .step(text("sort.filter"), List.of(node(NodeType.FILTER), chest, GuideItem.of(Id.minecraft("cobblestone"))), null)
        .line(text("sort.plain"))
        .build());
    GuideItem guardian = GolemItems.guideCore(GolemCoreType.GUARDIAN);
    pages.add(GuidePage.builder("guard", section, text("guard.title"), node(NodeType.GUARD))
        .unlockedBy(GolemGuardianCore.ID, 1)
        .step(text("guard.bind"), List.of(guardian), golem(GolemBody.IRON))
        .step(text("guard.node"), List.of(node(NodeType.GUARD)), null)
        .line(text("guard.line"))
        .build());
  }

  private static GuideBlock stacking(Skill<?> skill) {
    return GuideBlock.line(text("runes.stack").with("share", Math.round(falloff(skill) * 100D)));
  }

  private static double falloff(Skill<?> skill) {
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof GolemRunicAugments augments) {
        return augments.stackFalloff();
      }
    }
    return 0D;
  }

  private static void runes(List<GuidePage> pages, Skill<?> skill, List<Infusion> infusions) {
    Text section = text("section.runes");
    GuideItem crook = GolemItems.guideItem(GolemItemKind.CROOK);
    GuideItem blankRune = GolemItems.guideItem(GolemItemKind.BLANK_RUNE);
    GuideItem might = GolemItems.guideRune(new GolemRune(GolemRuneType.MIGHT, 1));
    PlinthSettings plinth = GolemancyRuntime.plinthSettings();
    GuideItem pedestal = GuideItem.of(plinth.pedestals().stream().sorted().findFirst().orElse(LODESTONE));
    pages.add(GuidePage.builder("plinth", section, text("plinth.title"), GuideItem.of(LODESTONE))
        .unlockedBy(GolemRunicAugments.ID, 1)
        .step(text("plinth.center"), List.of(GuideItem.of(LODESTONE)), null)
        .step(text("plinth.pedestals"), List.of(pedestal.times(4)), null)
        .step(text("plinth.load"), List.of(blankRune, GuideItem.of(Id.minecraft("iron_ingot")).times(2),
            GuideItem.of(Id.minecraft("piston")).times(2)), null)
        .step(text("plinth.start"), List.of(crook), might)
        .line(text("plinth.cost"))
        .build());
    pages.add(GuidePage.builder("runes", section, text("runes.title"), might)
        .unlockedBy(GolemRunicAugments.ID, 1)
        .step(text("runes.craft"), List.of(), blankRune)
        .step(text("runes.infuse"), List.of(blankRune), might)
        .step(text("runes.slot"), List.of(might, crook), null)
        .line(text("runes.slots"))
        .line(text("runes.tiers"))
        .add(stacking(skill))
        .line(text("runes.example").with("second", Math.round(falloff(skill) * 100D))
            .with("third", Math.round(falloff(skill) * falloff(skill) * 100D)))
        .build());
    GuideItem heart = GolemItems.guideItem(GolemItemKind.MASTERWORK_HEART);
    pages.add(GuidePage.builder("masterwork", section, text("masterwork.title"), heart)
        .unlockedBy(GolemMasterwork.ID, 1)
        .line(text("masterwork.line"))
        .step(text("masterwork.slot"), List.of(heart, crook), null)
        .line(text("masterwork.remove"))
        .build());
  }

  private static void items(List<GuidePage> pages, Skill<?> skill, Map<Id, Unlock> recipes, List<Infusion> infusions) {
    Text section = text("section.items");
    craft(pages, recipes, "crook", GolemItems.guideItem(GolemItemKind.CROOK), "golemancy-crook", List.of(text("item.crook")));
    craft(pages, recipes, "blank-core", GolemItems.guideItem(GolemItemKind.BLANK_CORE), "golemancy-blank-core",
        List.of(text("item.blank_core")), fits(GolemFit.core(GolemancyRuntime.settings(), GolemCoreType.BLANK)));
    for (GolemCoreType role : GolemCoreType.values()) {
      if (role != GolemCoreType.BLANK) {
        craft(pages, recipes, "core-" + role.id(), GolemItems.guideCore(role), "golemancy-" + role.id() + "-core",
            List.of(text("role." + role.id())), fits(GolemFit.core(GolemancyRuntime.settings(), role)));
      }
    }
    shattered(pages, section, skill);
    craft(pages, recipes, "blank-node", GolemItems.guideItem(GolemItemKind.BLANK_NODE), "golemancy-blank-node", List.of(text("item.blank_node")));
    for (NodeType type : NodeType.values()) {
      craft(pages, recipes, "node-" + type.id(), node(type), "golemancy-" + type.id() + "-node", List.of(text("node." + type.id())));
    }
    craft(pages, recipes, "blank-rune", GolemItems.guideItem(GolemItemKind.BLANK_RUNE), "golemancy-blank-rune", List.of(text("item.blank_rune")));
    for (GolemRuneType aspect : GolemRuneType.values()) {
      rune(pages, section, aspect, infusions);
    }
    heart(pages, section, infusions);
    pages.add(GuidePage.builder("dormant-golem", section, text("dormant.title"), GolemItems.guideGolem(GolemBody.IRON))
        .unlockedBy(GolemStasis.ID, 1)
        .line(text("dormant.line"))
        .row(text("dormant.bodies"), List.of(GolemItems.guideGolem(GolemBody.FROST), GolemItems.guideGolem(GolemBody.COPPER),
            GolemItems.guideGolem(GolemBody.IRON), GolemItems.guideGolem(GolemBody.BONE)))
        .build());
  }

  /** A page for a crafted item: its recipe, its lines and rows, unlocked where the recipe is; left out when no adaptation registers it. */
  private static void craft(List<GuidePage> pages, Map<Id, Unlock> recipes, String id, GuideItem icon, String recipe, List<Text> lines) {
    craft(pages, recipes, id, icon, recipe, lines, null);
  }

  private static void craft(List<GuidePage> pages, Map<Id, Unlock> recipes, String id, GuideItem icon, String recipe, List<Text> lines,
                            Fits fits) {
    Id key = Id.adapt(recipe);
    Unlock unlock = recipes.get(key);
    if (unlock == null) {
      return;
    }
    GuidePage.Builder page = GuidePage.builder(id, text("section.items"), icon.name() == null ? Text.literal(id) : icon.name(), icon)
        .unlockedBy(unlock.adaptation(), unlock.level())
        .craft(key);
    for (Text line : lines) {
      page.line(line);
    }
    if (fits != null) {
      page.row(text("fits"), fits.golems());
    }
    pages.add(page.build());
  }

  private static void shattered(List<GuidePage> pages, Text section, Skill<?> skill) {
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof GolemMending mending && mending.isEnabled()) {
        GuideItem shattered = GolemItems.guideItem(GolemItemKind.SHATTERED_CORE);
        pages.add(GuidePage.builder("shattered-core", section, text("shattered.title"), shattered)
            .unlockedBy(GolemMending.ID, mending.shatterLevel())
            .line(text("shattered.line"))
            .step(text("shattered.rebuild"), List.of(shattered), golem(GolemBody.IRON))
            .row(text("fits"), fits(GolemMending.shatteringBodies()).golems())
            .line(text("shattered.same"))
            .build());
      }
    }
  }

  private static void rune(List<GuidePage> pages, Text section, GolemRuneType aspect, List<Infusion> infusions) {
    List<Infusion> tiers = new ArrayList<>();
    for (Infusion infusion : infusions) {
      if (infusion.runeAspect().orElse(null) == aspect) {
        tiers.add(infusion);
      }
    }
    if (tiers.isEmpty()) {
      return;
    }
    tiers.sort(Comparator.comparingInt(Infusion::runeTier));
    GuideItem first = GolemItems.guideRune(new GolemRune(aspect, 1));
    GuidePage.Builder page = GuidePage.builder("rune-" + aspect.id(), section, Text.key("adapt.golemancy.item.rune.name").with("aspect", aspect.displayName()),
        first).unlockedBy(Id.parseAdapt(tiers.get(0).unlockAdaptation()), tiers.get(0).unlockLevel());
    for (Infusion tier : tiers) {
      page.step(text("rune.tier").with("tier", tier.runeTier()).with("levels", tier.essenceLevels()), ingredients(tier),
          GolemItems.guideRune(new GolemRune(aspect, tier.runeTier())));
    }
    for (int level = 1; level <= GolemRuneType.MAX_TIER; level++) {
      for (String line : GolemRunes.describe(new GolemRune(aspect, level), GolemMastery.Perks.NONE)) {
        page.line(text("rune.effect").with("tier", level).withMarkup("effect", line));
      }
    }
    page.row(text("fits"), fits(GolemFit.rune(aspect)).golems());
    pages.add(page.build());
  }

  private static void heart(List<GuidePage> pages, Text section, List<Infusion> infusions) {
    Optional<Infusion> recipe = infusions.stream().filter((Infusion infusion) -> infusion.runeTier() == 0).findFirst();
    if (recipe.isEmpty()) {
      return;
    }
    GuideItem heart = GolemItems.guideItem(GolemItemKind.MASTERWORK_HEART);
    pages.add(GuidePage.builder("masterwork-heart", section, text("heart.title"), heart)
        .unlockedBy(Id.parseAdapt(recipe.get().unlockAdaptation()), recipe.get().unlockLevel())
        .step(text("heart.infuse").with("levels", recipe.get().essenceLevels()), ingredients(recipe.get()), heart)
        .line(text("heart.line"))
        .row(text("fits"), fits(GolemFit.masterworkHeart()).golems())
        .build());
  }

  /** An infusion's center item, then its pedestal items, the same item counted once. */
  private static List<GuideItem> ingredients(Infusion infusion) {
    Map<Id, Integer> counts = new LinkedHashMap<>();
    counts.put(infusion.centerItem(), 1);
    for (Id pedestal : infusion.pedestalItems()) {
      counts.merge(pedestal, 1, Integer::sum);
    }
    List<GuideItem> items = new ArrayList<>(counts.size());
    for (Map.Entry<Id, Integer> entry : counts.entrySet()) {
      GuideItem item = GolemItems.guideItem(entry.getKey());
      items.add((item == null ? GuideItem.of(entry.getKey()) : item).times(entry.getValue()));
    }
    return items;
  }

  /** Which adaptation level registers each of the skill's recipes. */
  private static Map<Id, Unlock> recipeUnlocks(Skill<?> skill) {
    Map<Id, Unlock> unlocks = new LinkedHashMap<>();
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (!adaptation.isEnabled()) {
        continue;
      }
      for (RecipeSpec recipe : adaptation.getRecipes()) {
        unlocks.putIfAbsent(recipe.key(), new Unlock(adaptation.getId(), recipe.requiredLevel()));
      }
    }
    return unlocks;
  }

  private static Fits fits(Set<GolemBody> bodies) {
    List<GuideItem> golems = new ArrayList<>(bodies.size());
    for (GolemBody body : GolemBody.values()) {
      if (bodies.contains(body)) {
        golems.add(golem(body));
      }
    }
    return new Fits(golems);
  }

  private static GuideItem golem(GolemBody body) {
    return GolemItems.guideGolem(body);
  }

  private static GuideItem node(NodeType type) {
    return GolemItems.guideNode(type);
  }

  private static Text text(String key) {
    return Text.key(KEY + key);
  }

  private record Unlock(Id adaptation, int level) {
  }

  private record Fits(List<GuideItem> golems) {
  }
}

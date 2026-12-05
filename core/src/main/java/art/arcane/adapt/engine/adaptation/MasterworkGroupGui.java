package art.arcane.adapt.engine.adaptation;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationRequirement;
import art.arcane.adapt.api.content.MasterworkGroup;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.client.view.RecipeView;
import art.arcane.adapt.client.view.RecipeViews;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.engine.gui.RecipeGui;
import art.arcane.adapt.engine.gui.SettingsMenus;
import art.arcane.adapt.engine.masterwork.MasterworkGroups;
import art.arcane.adapt.engine.notification.AdaptHud;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptDebugMode;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.GuiMessages;
import art.arcane.adapt.localization.catalog.SnippetsMessages;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.util.common.format.C;
import art.arcane.adapt.util.common.inventorygui.GuiConfig;
import art.arcane.adapt.util.common.inventorygui.GuiElement;
import art.arcane.adapt.util.common.inventorygui.GuiFrame;
import art.arcane.adapt.util.common.inventorygui.GuiWindow;
import art.arcane.adapt.util.common.misc.CustomModel;
import art.arcane.adapt.util.common.misc.MenuSounds;
import art.arcane.adapt.util.common.misc.SoundPlayer;
import art.arcane.adapt.util.common.scheduling.Tasks;
import art.arcane.volmlib.util.format.Form;

import java.util.ArrayList;
import java.util.List;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;
import static art.arcane.volmlib.util.localization.MessageArgument.untrusted;

/**
 * The chest menus of a masterwork group: its entry on the skill page and its level page, where each level tile lists
 * what every member does at that level and a click learns or unlearns the whole group, and Recipes lists every member's
 * recipes.
 */
public final class MasterworkGroupGui {
  private MasterworkGroupGui() {
  }

  /** The group's name at {@code level}, in the skill's colour; the bare name below level 1. */
  public static String name(Skill<?> skill, MasterworkGroup group, int level) {
    String name = SkillHost.legacyColor(skill.getColor()) + group.label().resolve();
    return level > 0 ? name + " " + Form.toRoman(level) : name;
  }

  /**
   * The group's entry on the skill page: its name and level, what it is, its members at that level and its perk,
   * opening its level page.
   */
  public static GuiElement entry(Skill<?> skill, MasterworkGroup group, PlayerRef player, PlayerSkillLine line) {
    List<Adaptation<?>> members = MasterworkGroups.members(skill, group);
    int level = MasterworkGroups.level(line, members);
    GuiElement element = icon("mwg-" + group.id(), members.getFirst(), level)
        .setName(name(skill, group, level))
        .setEnchanted(level > 0)
        .addLore(levelLine(members, level))
        .setRole(MenuRole.NAVIGATION)
        .onLeftClick((MenuClick click) -> open(skill, group, player, 0));
    return about(element, skill, group, members, level);
  }

  /** The group's level page at {@code page}. */
  public static void open(Skill<?> skill, MasterworkGroup group, PlayerRef player, int page) {
    if (!Tasks.isPrimaryThread()) {
      Tasks.runEntity(player, () -> open(skill, group, player, page));
      return;
    }
    AdaptPlayer adaptPlayer = AdaptCore.get().getAdaptServer().getPlayer(player);
    PlayerSkillLine line = adaptPlayer == null ? null : adaptPlayer.getSkillLine(SkillHost.lineKey(skill));
    List<Adaptation<?>> members = MasterworkGroups.members(skill, group);
    if (line == null || members.isEmpty() || !MasterworkGroups.grouped(adaptPlayer.getData(), skill)) {
      ComponentHost.of(skill).openGui(player);
      return;
    }
    MenuSounds.play(player, MenuSounds.Action.OPEN);
    SoundPlayer sounds = SoundPlayer.of(player.world());
    int current = MasterworkGroups.level(line, members);
    boolean debug = AdaptDebugMode.isActive(player);
    List<Integer> levels = new ArrayList<>();
    for (int level = 1; level <= MasterworkGroups.maxLevel(members); level++) {
      levels.add(level);
    }
    GuiFrame.Layout<Integer> layout = GuiFrame.grid(levels, GuiFrame.COLUMNS);
    int currentPage = layout.clampedPage(page);

    GuiWindow window = new GuiWindow(player);
    GuiFrame.apply(window, "skill/" + SkillHost.lineKey(skill) + "|" + group.id(), layout.bodyRows());
    window.setLayout(MenuLayout.GRID);
    GuiFrame.subject(window, header(skill, group, members, adaptPlayer, line, current));
    GuiFrame.body(window, layout.page(currentPage), (GuiFrame.Cell<Integer> cell) -> {
      int level = cell.item();
      int cost = MasterworkGroups.costFor(members, level, current);
      int power = debug || current > 0 ? 0 : 1;
      LevelLore.State state = LevelLore.groupState(members, adaptPlayer, current, level, cost, power, debug);
      GuiElement element = icon("lp-" + level + "g", members.getFirst(), level)
          .setName(state.reachable() ? name(skill, group, level) : C.DARK_GRAY + C.stripColor(name(skill, group, level)))
          .setEnchanted(current >= level)
          .addLore(state.lines());
      if (current < level && AdaptationGuiSupport.isPermanentLearnConfirmationPending(player, members.getFirst(), level)) {
        element.addLore(C.GOLD + "" + C.BOLD + AdaptLanguage.text(GuiMessages.PACK_CONFIRM_LEARN));
      }
      return element
          .addLore(" ")
          .addLore(gains(skill, members, level))
          .onLeftClick((MenuClick click) -> clickLevel(skill, group, player, sounds, level, currentPage));
    });
    GuiFrame.back(window, () -> ComponentHost.of(skill).openGui(player));
    GuiFrame.pager(window, currentPage, layout.pageCount(), levels.size(), (int target) -> open(skill, group, player, target));
    SkillRegistry registry = AdaptCore.get().getAdaptServer().getSkillRegistry();
    List<RecipeView> recipes = new ArrayList<>();
    for (Adaptation<?> member : members) {
      recipes.addAll(RecipeViews.page(registry, player.uuid(), member));
    }
    if (!recipes.isEmpty()) {
      GuiFrame.footer(window, GuiFrame.Slot.LIST, AdaptationGuiSupport.recipesElement(() -> RecipeGui.open(player, skill,
          "skill/" + SkillHost.lineKey(skill) + "|" + group.id() + "|recipes",
          header(skill, group, members, adaptPlayer, line, current), recipes,
          RecipeViews.conditions(registry, player.uuid(), recipes), current, 0, () -> open(skill, group, player, currentPage))));
    }
    List<Adaptation<?>> configurable = configurable(members);
    if (AdaptConfig.get().isPlayerSettingsEnabled() && !configurable.isEmpty()) {
      GuiFrame.footer(window, GuiFrame.Slot.SETTINGS, SettingsMenus.opener("group-settings",
          () -> openSettings(skill, group, player, configurable, currentPage)));
    }
    window.setTitle(C.stripColor(group.label().resolve()));
    window.onClosed((GuiWindow closed) -> Tasks.runEntity(player, () -> AdaptationGuiSupport.onGuiClosed(player,
        () -> ComponentHost.of(skill).openGui(player))));
    window.open();
  }

  /** The members that have player settings, each opening its own settings; Back returns to the group's levels. */
  private static void openSettings(Skill<?> skill, MasterworkGroup group, PlayerRef player, List<Adaptation<?>> members, int page) {
    MenuSounds.play(player, MenuSounds.Action.OPEN);
    GuiFrame.Layout<Adaptation<?>> layout = GuiFrame.grid(members, GuiFrame.COLUMNS);
    GuiWindow window = new GuiWindow(player);
    GuiFrame.apply(window, "skill/" + SkillHost.lineKey(skill) + "|" + group.id() + "|settings", layout.bodyRows());
    window.setLayout(MenuLayout.GRID);
    GuiFrame.body(window, layout.page(0), (GuiFrame.Cell<Adaptation<?>> cell) -> icon("mwg-settings-" + cell.item().getId(), cell.item(), 1)
        .setName(cell.item().getShortName())
        .setRole(MenuRole.NAVIGATION)
        .onLeftClick((MenuClick click) -> AdaptationGuiSupport.openSettings(cell.item(), player, 0)));
    GuiFrame.back(window, () -> open(skill, group, player, page));
    window.setTitle(AdaptLanguage.text(GuiMessages.PACK_SETTINGS));
    window.onClosed((GuiWindow closed) -> Tasks.runEntity(player, () -> AdaptationGuiSupport.onGuiClosed(player,
        () -> open(skill, group, player, page))));
    window.open();
  }

  private static List<Adaptation<?>> configurable(List<Adaptation<?>> members) {
    List<Adaptation<?>> configurable = new ArrayList<>();
    for (Adaptation<?> member : members) {
      if (!member.getPlayerPreferences().isEmpty()) {
        configurable.add(member);
      }
    }
    return configurable;
  }

  private static GuiElement header(Skill<?> skill, MasterworkGroup group, List<Adaptation<?>> members, AdaptPlayer adaptPlayer,
                                   PlayerSkillLine line, int current) {
    GuiElement element = icon("adaptation-header", members.getFirst(), Math.max(1, current))
        .setName(name(skill, group, 0))
        .setEnchanted(current > 0)
        .addLore(levelLine(members, current))
        .addLore(C.AQUA + AdaptLanguage.text(GuiMessages.PACK_KNOWLEDGE, trusted("knowledge", line.getKnowledge())))
        .setRole(MenuRole.HEADER);
    about(element, skill, group, members, current);
    List<AdaptationRequirement> requirements = MasterworkGroups.requirements(members);
    if (!requirements.isEmpty()) {
      List<AdaptationRequirement> missing = new ArrayList<>();
      for (Adaptation<?> member : members) {
        missing.addAll(AdaptationRequirements.missing(member, adaptPlayer.getData()));
      }
      element.addLore(" ");
      for (AdaptationRequirement requirement : requirements) {
        boolean met = missing.stream().noneMatch((AdaptationRequirement absent) -> absent.adaptation().equals(requirement.adaptation()));
        element.addLore((met ? C.GREEN : C.RED) + AdaptLanguage.text(GuiMessages.REQUIRES,
            untrusted("requirement", AdaptationRequirements.describe(requirement))));
      }
    }
    return element;
  }

  /**
   * Adds what the group is to {@code element}: its description, each member at the level it acts at (grey while the
   * group is unlearned), and its perk when it has one.
   */
  private static GuiElement about(GuiElement element, Skill<?> skill, MasterworkGroup group, List<Adaptation<?>> members, int level) {
    String about = MasterworkGroups.about(skill, group);
    if (!about.isEmpty()) {
      element.addLore(C.GRAY + about);
    }
    element.addLore(" ");
    for (Adaptation<?> member : members) {
      int acting = Math.min(level, member.getMaxLevel());
      String name = C.stripColor(member.getShortName());
      element.addLore(acting > 0 ? C.WHITE + name + " " + SkillHost.legacyColor(skill.getColor()) + Form.toRoman(acting) : C.DARK_GRAY + name);
    }
    String perk = MasterworkGroups.perkLine(skill, group);
    if (!perk.isEmpty()) {
      element.addLore(" ").addLore(C.GOLD + perk);
    }
    return element;
  }

  /** What level {@code level} gives each member: the member headings in the skill's colour over their stats. */
  private static List<String> gains(Skill<?> skill, List<Adaptation<?>> members, int level) {
    List<String> lines = new ArrayList<>();
    for (String line : MasterworkGroups.levelLines(members, level)) {
      lines.add(MasterworkGroups.heading(line) ? SkillHost.legacyColor(skill.getColor()) + line : line);
    }
    return lines;
  }

  private static String levelLine(List<Adaptation<?>> members, int level) {
    if (level <= 0) {
      return C.DARK_GRAY + AdaptLanguage.text(GuiMessages.PACK_NOT_LEARNED);
    }
    return C.GREEN + AdaptLanguage.text(GuiMessages.PACK_LEVEL_OF, trusted("level", Form.toRoman(level)),
        trusted("maximum", Form.toRoman(MasterworkGroups.maxLevel(members))));
  }

  private static GuiElement icon(String id, Adaptation<?> member, int level) {
    CustomModel model = GuiConfig.adaptationModel(member.getId().toString(), member.getIcon().item(),
        AdaptationHost.of(member).getModel(Math.max(1, level)));
    return new GuiElement(id).setMaterial(model.material()).setModel(model);
  }

  private static void clickLevel(Skill<?> skill, MasterworkGroup group, PlayerRef player, SoundPlayer sounds, int level, int page) {
    AdaptPlayer adaptPlayer = AdaptCore.get().getAdaptServer().getPlayer(player);
    PlayerSkillLine line = adaptPlayer == null ? null : adaptPlayer.getSkillLine(SkillHost.lineKey(skill));
    List<Adaptation<?>> members = MasterworkGroups.members(skill, group);
    if (line == null || members.isEmpty()) {
      AdaptationGuiSupport.playRefused(player, sounds);
      return;
    }
    Adaptation<?> lead = members.getFirst();
    boolean debug = AdaptDebugMode.isActive(player);
    int current = MasterworkGroups.level(line, members);
    int delayTicks = AdaptConfig.get().getLearnUnlearnButtonDelayTicks();
    if (current >= level) {
      AdaptationLearningTransaction.Result result = AdaptationLearningTransaction.unlearn(lead, player, level - 1, debug);
      if (result == AdaptationLearningTransaction.Result.UNLEARNED) {
        AdaptationGuiSupport.playUnlearned(lead, player, sounds);
        title(player, delayTicks, C.GRAY + AdaptLanguage.text(SnippetsMessages.ADAPT_MENU_UNLEARNED_TITLE,
            trusted("adaptation", C.stripColor(name(skill, group, current)))));
      } else {
        AdaptationGuiSupport.playUnlearnRefused(player, sounds);
        if (result == AdaptationLearningTransaction.Result.REQUIRED_BY_DEPENDENTS) {
          AdaptationGuiSupport.messagePlayer(player, dependentsText(skill, group, members, adaptPlayer, level - 1));
        }
      }
    } else {
      if (AdaptationGuiSupport.learnGate(lead, player, adaptPlayer, level, debug) == AdaptationGuiSupport.LearnGate.CONFIRM_PERMANENT) {
        AdaptationGuiSupport.askPermanentConfirmation(player, sounds);
        Tasks.runEntity(player, () -> open(skill, group, player, page), 1);
        return;
      }
      AdaptationLearningTransaction.Result result = AdaptationLearningTransaction.learn(lead, player, level, debug);
      if (result == AdaptationLearningTransaction.Result.LEARNED) {
        AdaptationGuiSupport.playLearned(lead, player, sounds);
        title(player, delayTicks, C.GRAY + AdaptLanguage.text(SnippetsMessages.ADAPT_MENU_LEARNED_TITLE,
            trusted("adaptation", C.stripColor(name(skill, group, level)))));
      } else {
        AdaptationGuiSupport.playRefused(player, sounds);
        String text = result == AdaptationLearningTransaction.Result.REQUIREMENTS_MISSING
            ? missingText(skill, group, members, adaptPlayer)
            : AdaptationGuiSupport.learningFailureText(lead, adaptPlayer, result);
        if (!text.isEmpty()) {
          AdaptationGuiSupport.messagePlayer(player, text);
        }
      }
    }
    AdaptationGuiSupport.closeCurrentAdaptationGui(player);
    Tasks.runEntity(player, () -> open(skill, group, player, page), Math.max(1, delayTicks));
  }

  private static void title(PlayerRef player, int delayTicks, String text) {
    if (delayTicks != 0) {
      AdaptHud.guiTitle(player, " ", text);
    }
  }

  private static String missingText(Skill<?> skill, MasterworkGroup group, List<Adaptation<?>> members, AdaptPlayer adaptPlayer) {
    List<AdaptationRequirement> missing = new ArrayList<>();
    for (Adaptation<?> member : members) {
      for (AdaptationRequirement requirement : AdaptationRequirements.missing(member, adaptPlayer.getData())) {
        if (!missing.contains(requirement)) {
          missing.add(requirement);
        }
      }
    }
    return AdaptLanguage.text(GuiMessages.REQUIREMENTS_MISSING,
        trusted("requirements", AdaptationRequirements.describe(missing)),
        trusted("adaptation", C.stripColor(name(skill, group, 0))));
  }

  private static String dependentsText(Skill<?> skill, MasterworkGroup group, List<Adaptation<?>> members, AdaptPlayer adaptPlayer,
                                       int target) {
    List<Adaptation<?>> dependents = new ArrayList<>();
    for (Adaptation<?> member : members) {
      for (Adaptation<?> dependent : AdaptationRequirements.dependents(member, adaptPlayer.getData(), target)) {
        if (!dependents.contains(dependent)) {
          dependents.add(dependent);
        }
      }
    }
    return AdaptLanguage.text(GuiMessages.REQUIRED_BY_DEPENDENTS,
        trusted("dependents", AdaptationRequirements.names(dependents)),
        trusted("adaptation", C.stripColor(name(skill, group, 0))));
  }
}

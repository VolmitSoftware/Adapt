package art.arcane.adapt.engine.gui;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.api.player.MasterworkResult;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.client.server.ScreenActions;
import art.arcane.adapt.client.view.MasterworkGains;
import art.arcane.adapt.client.view.MasterworkPage;
import art.arcane.adapt.client.view.MutationEntry;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.MasterworkSummary;
import art.arcane.adapt.engine.notification.AdaptHud;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.MasterworkMessages;
import art.arcane.adapt.localization.catalog.MutationMessages;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.inventorygui.GuiElement;
import art.arcane.adapt.util.common.inventorygui.GuiFrame;
import art.arcane.adapt.util.common.inventorygui.GuiTheme;
import art.arcane.adapt.util.common.inventorygui.GuiWindow;
import art.arcane.adapt.util.common.misc.MenuSounds;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;

/**
 * What masterworking a skill gives this player, before and after they do: the sections of {@link MasterworkPage} as a
 * list, one row per section with its heading in the first column, laid out as the mutation's gains are. A Mastery's
 * row holds what buys it, then the adaptations it binds; a click buys it, or opens the adaptation. The action
 * slot holds Masterwork, which opens the {@link MasterworkRitual}, or what blocks it, or Masterworked; in debug mode a
 * masterworked skill's tools slot undoes it on a second click.
 */
public final class MasterworkBonuses {
  private static final Id MASTERWORK = Id.minecraft("netherite_upgrade_smithing_template");
  private static final Id PERK = Id.minecraft("nether_star");
  private static final Id LEVELS = Id.minecraft("experience_bottle");
  private static final Id MASTERY = Id.minecraft("iron_chain");
  private static final Id CAPSTONE = Id.minecraft("beacon");
  private static final Id WHEN_LEARNED = Id.minecraft("book");
  private static final Id COST = Id.minecraft("gold_nugget");
  private static final Id CLOSES = Id.minecraft("barrier");
  private static final Id UNDO = Id.minecraft("grindstone");
  private static final Id ARMED = Id.minecraft("red_stained_glass_pane");

  private MasterworkBonuses() {
  }

  /** Opens the skill's masterwork page on its first page; Back returns to the skill's page. */
  public static void open(PlayerRef player, Skill<?> skill) {
    open(player, skill, 0, false);
  }

  private static void open(PlayerRef player, Skill<?> skill, int page, boolean armed) {
    if (!AdaptApi.scheduler().isTickThread()) {
      AdaptApi.scheduler().runEntity(player, () -> open(player, skill, page, armed));
      return;
    }
    AdaptPlayer adaptPlayer = adaptPlayer(player);
    if (adaptPlayer == null) {
      return;
    }
    PlayerData data = adaptPlayer.getData();
    MasterworkGains gains = MasterworkSummary.of(skill, data);
    List<MasterworkPage.Section> sections = MasterworkPage.of(gains, MasterworkWords.INSTANCE,
        MasterworkGui.standing(skill, data) == MasterworkGui.Standing.DONE, AdaptConfig.get().getMutations().getRequiredSkillLevel());
    List<List<MasterworkPage.Entry>> groups = new ArrayList<>(sections.size());
    int total = 0;
    for (MasterworkPage.Section section : sections) {
      groups.add(section.entries());
      total += section.entries().size();
    }
    GuiFrame.Layout<MasterworkPage.Entry> layout = GuiFrame.groups(groups, true);
    int shown = layout.clampedPage(page);
    if (page == 0 && !armed) {
      MenuSounds.play(player, MenuSounds.Action.OPEN);
    }
    GuiWindow window = new GuiWindow(player);
    GuiFrame.apply(window, "masterwork/bonuses/" + SkillHost.lineKey(skill), layout.bodyRows());
    window.setLayout(MenuLayout.LIST).setTheme(skill.getId());
    GuiFrame.subject(window, SkillCards.icon("masterwork-skill", skill)
        .setName(SkillHost.of(skill).masterworkDisplayName(0))
        .setEnchanted(true)
        .setRole(MenuRole.HEADER));
    GuiFrame.body(window, layout.page(shown), (GuiFrame.Cell<MasterworkPage.Entry> cell) -> cell.heading()
        ? heading(sections.get(cell.group()))
        : menuLabel(skill, cell.item(), entry(cell.item(), opener(player, skill, cell.item(), shown)))
            .setSection(sections.get(cell.group()).heading()));
    GuiFrame.back(window, () -> ComponentHost.of(skill).openGui(player));
    GuiFrame.pager(window, shown, layout.pageCount(), total, (int target) -> open(player, skill, target, false));
    MasterworkGui.Standing standing = MasterworkGui.standing(skill, data);
    GuiElement action = action(player, skill, standing, sections);
    if (action != null) {
      GuiFrame.footer(window, GuiFrame.Slot.ACTION, action);
    }
    if (MasterworkGui.offersUnmasterwork(skill, data, player)) {
      GuiFrame.footer(window, GuiFrame.Slot.TOOLS, undo(player, skill, shown, armed));
    }
    window.setTitle(SkillHost.of(skill).masterworkDisplayName(0));
    window.open();
  }

  /** The action slot: Masterwork for a player who may, what blocks it otherwise, or Masterworked once done. */
  private static GuiElement action(PlayerRef player, Skill<?> skill, MasterworkGui.Standing standing,
                                   List<MasterworkPage.Section> sections) {
    if (standing == MasterworkGui.Standing.DONE) {
      return GuiTheme.element("masterwork-done", MASTERWORK, "gui", "masterwork", "perk")
          .setName(TextFormat.GOLD + SkillHost.MASTERWORK_EMBLEM + " " + AdaptLanguage.text(MasterworkMessages.MASTERWORKED))
          .setEnchanted(true)
          .setRole(MenuRole.INFO);
    }
    if (!player.hasPermission(MasterworkGui.PERMISSION)) {
      return null;
    }
    if (standing == MasterworkGui.Standing.READY) {
      return GuiTheme.element("masterwork", MASTERWORK, "gui", "masterwork", "masterwork")
          .setName(TextFormat.GOLD + AdaptLanguage.text(MasterworkMessages.MASTERWORK))
          .setEnchanted(true)
          .addLore(terms(sections))
          .setRole(MenuRole.ACTION)
          .onLeftClick((MenuClick e) -> MasterworkRitual.open(player, skill));
    }
    return GuiTheme.element("masterwork", MASTERWORK, "gui", "masterwork", "blocked")
        .setName(TextFormat.DARK_GRAY + AdaptLanguage.text(MasterworkMessages.MASTERWORK))
        .addLore(TextFormat.RED + (standing == MasterworkGui.Standing.MUTATED
            ? AdaptLanguage.text(MasterworkMessages.MUTATED)
            : AdaptLanguage.text(MutationMessages.NEEDS_LEVEL,
                trusted("level", AdaptConfig.get().getMutations().getRequiredSkillLevel()))))
        .setRole(MenuRole.INFO);
  }

  /** What masterworking costs, each as its label and value, then what it closes off in red: the lines the action carries. */
  static List<String> terms(List<MasterworkPage.Section> sections) {
    List<String> lines = new ArrayList<>(4);
    for (MasterworkPage.Section section : sections) {
      for (MasterworkPage.Entry entry : section.entries()) {
        if (section.kind() == MasterworkPage.Kind.COST) {
          lines.add(TextFormat.GRAY + entry.name() + " " + TextFormat.WHITE + entry.value());
        } else if (section.kind() == MasterworkPage.Kind.CLOSES) {
          lines.add(TextFormat.RED + entry.name());
        }
      }
    }
    return lines;
  }

  /** The debug-mode undo: the first click arms it, the second undoes the masterwork and reopens the page. */
  private static GuiElement undo(PlayerRef player, Skill<?> skill, int page, boolean armed) {
    if (!armed) {
      return GuiTheme.element("masterwork-undo", UNDO, "gui", "masterwork", "undo")
          .setName(TextFormat.RED + AdaptLanguage.text(MasterworkMessages.UNMASTERWORK))
          .setRole(MenuRole.ACTION)
          .onLeftClick((MenuClick e) -> {
            MenuSounds.play(player, MenuSounds.Action.ARM);
            open(player, skill, page, true);
          });
    }
    return GuiTheme.element("masterwork-undo", ARMED, "gui", "masterwork", "armed")
        .setName(TextFormat.RED + AdaptLanguage.text(MasterworkMessages.UNMASTERWORK_CONFIRM))
        .setHint(MenuHint.destructive(AdaptLanguage.text(MasterworkMessages.UNMASTERWORK_CONFIRM)))
        .setRole(MenuRole.ACTION)
        .onLeftClick((MenuClick e) -> {
          AdaptPlayer adaptPlayer = adaptPlayer(player);
          if (adaptPlayer == null || !MasterworkGui.offersUnmasterwork(skill, adaptPlayer.getData(), player)) {
            return;
          }
          MasterworkResult result = PlayerApi.profile(adaptPlayer).unmasterwork(skill.getId());
          AdaptHud.actionBar(player, (result.succeeded() ? TextFormat.GREEN : TextFormat.RED)
              + MasterworkGui.resultText(result.status(), skill.getLocalizedName(), player.name()));
          open(player, skill, 0, false);
        });
  }

  private static GuiElement heading(MasterworkPage.Section section) {
    Id material = switch (section.kind()) {
      case PERK -> PERK;
      case LEVELS -> LEVELS;
      case MASTERY -> MASTERY;
      case CAPSTONE -> CAPSTONE;
      case WHEN_LEARNED -> WHEN_LEARNED;
      case COST -> COST;
      case CLOSES -> CLOSES;
    };
    return new GuiElement("section-" + section.kind().name().toLowerCase(Locale.ROOT)).setMaterial(material)
        .setName((section.kind() == MasterworkPage.Kind.CLOSES ? TextFormat.RED : TextFormat.GOLD) + section.heading())
        .setRole(MenuRole.DECORATION);
  }

  /** One entry as the mutation lists show theirs, with its value and lines in the colours of how it reads. */
  private static GuiElement entry(MasterworkPage.Entry entry, Runnable open) {
    TextFormat name = switch (entry.tone()) {
      case GAIN -> TextFormat.WHITE;
      case OFFER -> TextFormat.GREEN;
      case STILL -> TextFormat.GRAY;
      case CLOSED -> TextFormat.RED;
    };
    GuiElement element = MutationGui.entryElement(new MutationEntry(entry.id(), entry.icon(), entry.name(), "", entry.level()))
        .setName(name + entry.name())
        .setRole(open == null ? MenuRole.INFO : MenuRole.ENTRY);
    if (open != null) {
      element.onLeftClick((MenuClick e) -> open.run());
    }
    if (!entry.value().isEmpty()) {
      element.addLore(switch (entry.tone()) {
        case GAIN -> TextFormat.GOLD;
        case OFFER -> TextFormat.GREEN;
        case STILL, CLOSED -> TextFormat.DARK_GRAY;
      } + entry.value());
    }
    for (String line : entry.lines()) {
      element.addLore(TextFormat.YELLOW + line);
    }
    return element;
  }

  /**
   * What a click on {@code entry} does: buys the Mastery or capstone it offers, opens its adaptation's page for an
   * entry of the skill's adaptations, else nothing.
   */
  private static Runnable opener(PlayerRef player, Skill<?> skill, MasterworkPage.Entry entry, int page) {
    boolean capstone = MasterworkPage.CAPSTONE.equals(entry.id());
    if (menu(skill, entry) != null) {
      return () -> {
        AdaptCore core = AdaptCore.current();
        if (core == null || core.getAdaptServer() == null || !ScreenActions.openMasteryMenu(core.getAdaptServer().getSkillRegistry(),
            player, SkillHost.lineKey(skill), entry.id().substring(MasterworkPage.MASTERY.length()))) {
          MenuSounds.play(player, MenuSounds.Action.REFUSE);
        }
      };
    }
    if (capstone || entry.id().startsWith(MasterworkPage.MASTERY)) {
      return entry.tone() != MasterworkPage.Tone.OFFER ? null : () -> {
        AdaptCore core = AdaptCore.current();
        Masteries.Purchase purchase = core == null || core.getAdaptServer() == null ? null
            : ScreenActions.buyMastery(core.getAdaptServer().getSkillRegistry(), player, adaptPlayer(player),
                SkillHost.lineKey(skill), capstone ? null : entry.id().substring(MasterworkPage.MASTERY.length()));
        if (purchase != Masteries.Purchase.BOUGHT) {
          MenuSounds.play(player, MenuSounds.Action.REFUSE);
        }
        open(player, skill, page, false);
      };
    }
    Adaptation<?> adaptation = SkillMutations.find(skill, entry.id());
    return adaptation == null ? null : () -> ComponentHost.of(adaptation).openGui(player);
  }

  /** The label of the own menu of the bought Mastery {@code entry} names, or null when it is none. */
  private static String menu(Skill<?> skill, MasterworkPage.Entry entry) {
    if (entry.tone() != MasterworkPage.Tone.GAIN || !entry.id().startsWith(MasterworkPage.MASTERY)) {
      return null;
    }
    Id mastery = Id.tryParse(entry.id().substring(MasterworkPage.MASTERY.length()));
    return mastery == null ? null : skill.masteryMenu(mastery).map((Text label) -> label.resolve()).orElse(null);
  }

  /** {@code element} with the label of its Mastery's own menu as its click action and last line, when it has one. */
  private static GuiElement menuLabel(Skill<?> skill, MasterworkPage.Entry entry, GuiElement element) {
    String label = menu(skill, entry);
    return label == null ? element : element.setActionLabel(ClickKind.LEFT, label).addLore(TextFormat.GREEN + label);
  }

  private static AdaptPlayer adaptPlayer(PlayerRef player) {
    AdaptCore core = AdaptCore.current();
    return core == null || core.getAdaptServer() == null || player == null ? null : core.getAdaptServer().getPlayer(player);
  }
}

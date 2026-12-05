package art.arcane.adapt.engine.gui;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.player.MasterworkResult;
import art.arcane.adapt.engine.adaptation.AdaptationHost;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.engine.masterwork.MasterworkGroups;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.notification.AdaptHud;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.world.AdaptDebugMode;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.CommandRuntimeMessages;
import art.arcane.adapt.localization.catalog.GuiMessages;
import art.arcane.adapt.localization.catalog.MasterworkMessages;
import art.arcane.adapt.localization.catalog.MutationMessages;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.inventorygui.GuiElement;
import art.arcane.adapt.util.common.inventorygui.GuiFrame;
import art.arcane.adapt.util.common.inventorygui.GuiTheme;
import art.arcane.adapt.util.common.inventorygui.GuiWindow;
import art.arcane.adapt.util.common.misc.MenuSounds;
import art.arcane.volmlib.util.format.Form;

import java.util.ArrayList;
import java.util.List;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;
import static art.arcane.volmlib.util.localization.MessageArgument.untrusted;

/**
 * Masterwork on a skill's chest page: the header bar's right corner shows Masterwork, ready or blocked, and opens the
 * skill's {@link MasterworkRitual}; once masterworked the same corner shows the perk, and in debug mode the left corner
 * offers to undo it.
 */
public final class MasterworkGui {
  /** The header column of Masterwork, and of the perk once masterworked. */
  public static final int COLUMN = 8;
  /** The header column of the debug-mode undo. */
  public static final int UNDO_COLUMN = 0;
  /** Lets a player masterwork their own skills. */
  public static final String PERMISSION = "adapt.masterwork";
  /** Lets a player masterwork for another player and, in debug mode, undo another player's masterworks. */
  public static final String RESET_PERMISSION = "adapt.masterwork.reset";
  private static final Id MASTERWORK = Id.minecraft("netherite_upgrade_smithing_template");
  private static final Id ARMED = Id.minecraft("red_stained_glass_pane");
  private static final Id UNDO = Id.minecraft("grindstone");

  private MasterworkGui() {
  }

  /** Where a skill stands on the way to its masterwork. */
  public enum Standing {
    DONE,
    READY,
    CLIMBING,
    MUTATED
  }

  /**
   * Places the skill's masterwork on a skill page's header bar: the perk once masterworked, with the debug-mode undo;
   * else, for a player holding {@link #PERMISSION}, Masterwork, ready or showing what blocks it.
   */
  public static void place(GuiWindow window, Skill<?> skill, PlayerRef player, PlayerData data) {
    Standing standing = standing(skill, data);
    if (standing == Standing.DONE) {
      GuiFrame.header(window, COLUMN, perk(skill, player));
      if (AdaptDebugMode.isActive(player)) {
        GuiFrame.header(window, UNDO_COLUMN, undoButton(window, skill, player, false));
      }
      return;
    }
    if (!player.hasPermission(PERMISSION)) {
      return;
    }
    GuiFrame.header(window, COLUMN, standing == Standing.READY
        ? masterworkButton(skill, player)
        : blockedButton(skill, player, standing == Standing.MUTATED, standing == Standing.MUTATED
            ? AdaptLanguage.text(MasterworkMessages.MUTATED)
            : AdaptLanguage.text(MutationMessages.NEEDS_LEVEL, trusted("level", required()))));
  }

  /** Whether a skill's menus offer to undo its masterwork to {@code player}: a masterworked skill, viewed in debug mode. */
  public static boolean offersUnmasterwork(Skill<?> skill, PlayerData data, PlayerRef player) {
    return skill != null && data != null && data.isMasterworked(skill.getId()) && AdaptDebugMode.isActive(player);
  }

  /** Where the skill stands for this player under the masterwork rules. */
  public static Standing standing(Skill<?> skill, PlayerData data) {
    return switch (SkillMasterworks.check(data, skill, AdaptConfig.get().getMutations())) {
      case ALREADY_MASTERWORKED -> Standing.DONE;
      case MASTERWORKED -> Standing.READY;
      case LEVEL_TOO_LOW -> Standing.CLIMBING;
      default -> Standing.MUTATED;
    };
  }

  /**
   * The line a skill's card carries about its masterwork: the perk once masterworked, else ready or the skill's level
   * against the masterwork level; nothing for a mutated skill, or before the masterwork for a player without
   * {@link #PERMISSION}.
   */
  public static List<String> cardLore(Skill<?> skill, PlayerRef player, PlayerData data) {
    Standing standing = standing(skill, data);
    if (standing == Standing.MUTATED || (standing != Standing.DONE && !player.hasPermission(PERMISSION))) {
      return List.of();
    }
    return List.of(stateLine(skill, standing, data));
  }

  /** {@code /adapt masterwork} without a skill: a heading, then each skill's name and where it stands. */
  public static List<String> listLines(List<Skill<?>> skills, PlayerData data) {
    List<String> lines = new ArrayList<>(skills.size() + 1);
    lines.add(TextFormat.GOLD + AdaptLanguage.text(MasterworkMessages.MASTERWORK));
    for (Skill<?> skill : skills) {
      Standing standing = standing(skill, data);
      lines.add(standing == Standing.DONE
          ? SkillHost.of(skill).masterworkDisplayName(0) + TextFormat.RESET + " " + TextFormat.YELLOW + SkillHost.of(skill).masterworkPerk()
          : skill.getDisplayName() + TextFormat.RESET + " " + stateLine(skill, standing, data));
    }
    return lines;
  }

  /** An adaptation's level of its max, with the levels a masterwork adds after it once learned. */
  public static String levelLine(Adaptation<?> adaptation, PlayerData data, int level) {
    if (level <= 0) {
      return TextFormat.DARK_GRAY + AdaptLanguage.text(GuiMessages.PACK_NOT_LEARNED);
    }
    String line = TextFormat.GREEN + AdaptLanguage.text(GuiMessages.PACK_LEVEL_OF, trusted("level", Form.toRoman(level)),
        trusted("maximum", Form.toRoman(adaptation.getMaxLevel())));
    int bonus = SkillMasterworks.raisedLevels(data, adaptation, level);
    return bonus > 0 ? line + TextFormat.GOLD + " +" + Form.toRoman(bonus) : line;
  }

  private static String stateLine(Skill<?> skill, Standing standing, PlayerData data) {
    String emblem = SkillHost.MASTERWORK_EMBLEM + " ";
    return switch (standing) {
      case DONE -> TextFormat.GOLD + emblem + TextFormat.YELLOW + SkillHost.of(skill).masterworkPerk();
      case READY -> TextFormat.GOLD + emblem + AdaptLanguage.text(MasterworkMessages.READY);
      case CLIMBING -> TextFormat.DARK_GRAY + emblem + TextFormat.GRAY + AdaptLanguage.text(MasterworkMessages.PROGRESS,
          trusted("level", level(skill, data)), trusted("required", required()));
      case MUTATED -> TextFormat.DARK_GRAY + AdaptLanguage.text(MasterworkMessages.MUTATED);
    };
  }

  private static int level(Skill<?> skill, PlayerData data) {
    PlayerSkillLine line = data.getSkillLineNullable(SkillHost.lineKey(skill));
    return line == null ? 0 : line.getLevel();
  }

  private static int required() {
    return AdaptConfig.get().getMutations().getRequiredSkillLevel();
  }

  /** The page title of a masterworked skill: its masterwork title in the skill's style, with the level. */
  public static String title(Skill<?> skill, int level) {
    return SkillHost.of(skill).masterworkDisplayName(level);
  }

  /**
   * The enhancement an adaptation's page lists: its masterwork text under a Masterworked label once the skill is
   * masterworked, dimmed under a Masterwork label before; nothing when the adaptation declares no text.
   */
  public static List<String> enhancementLore(Adaptation<?> adaptation, PlayerData data) {
    String text = AdaptationHost.of(adaptation).masterworkText();
    if (text.isBlank()) {
      return List.of();
    }
    if (data.isMasterworked(adaptation.getSkillId())) {
      return List.of(" ", TextFormat.GOLD + SkillHost.MASTERWORK_EMBLEM + " " + AdaptLanguage.text(MasterworkMessages.MASTERWORKED),
          TextFormat.YELLOW + text);
    }
    return List.of(" ", TextFormat.DARK_GRAY + AdaptLanguage.text(MasterworkMessages.MASTERWORK), TextFormat.DARK_GRAY + text);
  }

  /** The player-facing text of a masterwork result about the skill named {@code name}. */
  public static String resultText(MasterworkResult.Status status, String name, String playerName) {
    return switch (status) {
      case MASTERWORKED -> AdaptLanguage.text(CommandRuntimeMessages.MASTERWORK_CREATED, untrusted("skill", name));
      case UNMASTERWORKED -> AdaptLanguage.text(CommandRuntimeMessages.MASTERWORK_REMOVED, untrusted("skill", name),
          untrusted("player", playerName));
      case UNKNOWN_SKILL -> AdaptLanguage.text(CommandRuntimeMessages.MASTERWORK_UNKNOWN_SKILL);
      case UNAVAILABLE_SKILL -> AdaptLanguage.text(CommandRuntimeMessages.MASTERWORK_UNAVAILABLE_SKILL);
      case MUTATED -> AdaptLanguage.text(CommandRuntimeMessages.MASTERWORK_MUTATED);
      case ALREADY_MASTERWORKED -> AdaptLanguage.text(CommandRuntimeMessages.MASTERWORK_ALREADY, untrusted("skill", name));
      case NOT_MASTERWORKED -> AdaptLanguage.text(CommandRuntimeMessages.MASTERWORK_NOT_HELD, untrusted("skill", name),
          untrusted("player", playerName));
      case LEVEL_TOO_LOW -> AdaptLanguage.text(CommandRuntimeMessages.MASTERWORK_LEVEL_TOO_LOW,
          trusted("level", AdaptConfig.get().getMutations().getRequiredSkillLevel()));
      case CANCELLED -> AdaptLanguage.text(CommandRuntimeMessages.MASTERWORK_CANCELLED);
    };
  }

  private static GuiElement perk(Skill<?> skill, PlayerRef player) {
    return GuiTheme.element("masterwork-perk", MASTERWORK, "gui", "masterwork", "perk")
        .setName(TextFormat.GOLD + SkillHost.MASTERWORK_EMBLEM + " " + AdaptLanguage.text(MasterworkMessages.MASTERWORKED))
        .setEnchanted(true)
        .addLore(perkLore(skill))
        .setRole(MenuRole.ACTION)
        .onLeftClick((MenuClick e) -> MasterworkBonuses.open(player, skill));
  }

  /** What masterworking the skill gives: its perk line, then its masterwork groups or the levels its adaptations gain. */
  static List<String> perkLore(Skill<?> skill) {
    List<String> lore = new ArrayList<>(2);
    String perk = SkillHost.of(skill).masterworkPerk();
    if (!perk.isBlank()) {
      lore.add(TextFormat.YELLOW + perk);
    }
    int bonus = AdaptConfig.get().getMasterwork().getBonusLevels();
    if (!skill.getMasterworkGroups().isEmpty()) {
      lore.add(TextFormat.GRAY + AdaptLanguage.text(MasterworkMessages.GROUPED, untrusted("groups", MasterworkGroups.names(skill))));
    } else if (bonus > 0) {
      lore.add(TextFormat.GRAY + AdaptLanguage.text(MasterworkMessages.BONUS, trusted("levels", bonus)));
    }
    return lore;
  }

  private static GuiElement masterworkButton(Skill<?> skill, PlayerRef player) {
    return GuiTheme.element("masterwork", MASTERWORK, "gui", "masterwork", "masterwork")
        .setName(TextFormat.GOLD + AdaptLanguage.text(MasterworkMessages.MASTERWORK))
        .setEnchanted(true)
        .addLore(perkLore(skill))
        .addLore(TextFormat.RED + AdaptLanguage.text(MasterworkMessages.ONE_PATH))
        .setRole(MenuRole.ACTION)
        .onLeftClick((MenuClick e) -> MasterworkBonuses.open(player, skill));
  }

  private static GuiElement blockedButton(Skill<?> skill, PlayerRef player, boolean mutated, String reason) {
    List<String> lore = new ArrayList<>();
    for (String line : perkLore(skill)) {
      lore.add(TextFormat.DARK_GRAY + TextFormat.strip(line));
    }
    lore.add(TextFormat.RED + reason);
    if (!mutated) {
      lore.add(TextFormat.RED + AdaptLanguage.text(MasterworkMessages.ONE_PATH));
    }
    GuiElement blocked = GuiTheme.element("masterwork", MASTERWORK, "gui", "masterwork", "blocked")
        .setName(TextFormat.DARK_GRAY + AdaptLanguage.text(MasterworkMessages.MASTERWORK))
        .addLore(lore);
    return mutated ? blocked.setRole(MenuRole.INFO)
        : blocked.setRole(MenuRole.ACTION).onLeftClick((MenuClick e) -> MasterworkBonuses.open(player, skill));
  }

  /**
   * Masterworks the skill for the player and reopens its page; a refusal is told on the action bar, a success by
   * {@link art.arcane.adapt.engine.masterwork.MasterworkMoment}.
   */
  static void complete(PlayerRef player, Skill<?> skill) {
    AdaptPlayer adaptPlayer = adaptPlayer(player);
    if (adaptPlayer == null || !player.hasPermission(PERMISSION)) {
      return;
    }
    MasterworkResult result = PlayerApi.profile(adaptPlayer).masterwork(skill.getId());
    if (!result.succeeded()) {
      AdaptHud.actionBar(player, TextFormat.RED + resultText(result.status(), skill.getLocalizedName(), player.name()));
    }
    ComponentHost.of(skill).openGui(player);
  }

  private static GuiElement undoButton(GuiWindow window, Skill<?> skill, PlayerRef player, boolean armed) {
    if (!armed) {
      return GuiTheme.element("masterwork-undo", UNDO, "gui", "masterwork", "undo")
          .setName(TextFormat.RED + AdaptLanguage.text(MasterworkMessages.UNMASTERWORK))
          .setRole(MenuRole.ACTION)
          .onLeftClick((MenuClick e) -> {
            MenuSounds.play(player, MenuSounds.Action.ARM);
            GuiFrame.header(window, UNDO_COLUMN, undoButton(window, skill, player, true));
            window.update();
          });
    }
    return GuiTheme.element("masterwork-undo", ARMED, "gui", "masterwork", "armed")
        .setName(TextFormat.RED + AdaptLanguage.text(MasterworkMessages.UNMASTERWORK_CONFIRM))
        .setHint(MenuHint.destructive(AdaptLanguage.text(MasterworkMessages.UNMASTERWORK_CONFIRM)))
        .setRole(MenuRole.ACTION)
        .onLeftClick((MenuClick e) -> {
          window.close();
          AdaptPlayer adaptPlayer = adaptPlayer(player);
          if (adaptPlayer == null || !AdaptDebugMode.isActive(player)) {
            return;
          }
          MasterworkResult result = PlayerApi.profile(adaptPlayer).unmasterwork(skill.getId());
          AdaptHud.actionBar(player, (result.succeeded() ? TextFormat.GREEN : TextFormat.RED)
              + resultText(result.status(), skill.getLocalizedName(), player.name()));
          ComponentHost.of(skill).openGui(player);
        });
  }

  private static AdaptPlayer adaptPlayer(PlayerRef player) {
    AdaptCore core = AdaptCore.current();
    return core == null || core.getAdaptServer() == null || player == null ? null : core.getAdaptServer().getPlayer(player);
  }
}

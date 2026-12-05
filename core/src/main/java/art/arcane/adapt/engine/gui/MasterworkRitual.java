package art.arcane.adapt.engine.gui;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.client.view.MasterworkGains;
import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.engine.adaptation.AdaptationHost;
import art.arcane.adapt.engine.masterwork.MasterworkSummary;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.MasterworkMessages;
import art.arcane.adapt.localization.catalog.MutationMessages;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.inventorygui.GuiConfig;
import art.arcane.adapt.util.common.inventorygui.GuiElement;
import art.arcane.adapt.util.common.inventorygui.GuiFrame;
import art.arcane.adapt.util.common.inventorygui.GuiTheme;
import art.arcane.adapt.util.common.inventorygui.GuiWindow;
import art.arcane.adapt.util.common.misc.CustomModel;
import art.arcane.adapt.util.common.misc.MenuSounds;
import art.arcane.volmlib.util.format.Form;

import java.util.Map;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;
import static art.arcane.volmlib.util.localization.MessageArgument.untrusted;

/**
 * The masterwork screen of one skill: the skill under its masterwork name in the header, then what the masterwork does
 * for this player. The top row holds the perk, the levels the learned adaptations gain, that it closes mutation and
 * that it is permanent, between two of the skill's tools; under it one cell for each adaptation that gains something,
 * learned ones first; Masterwork sits at the centre of the bottom row, in a line of panes in the skill's colours, and
 * masterworks on one click.
 */
public final class MasterworkRitual {
  private static final int BODY_ROWS = GuiFrame.MAX_BODY_ROWS;
  private static final int SUMMARY_ROW = 0;
  private static final int GAIN_ROWS = BODY_ROWS - 2;
  private static final int GAIN_WIDTH = GuiFrame.COLUMNS - 2;
  private static final int CONFIRM_ROW = BODY_ROWS - 1;
  private static final int LEVEL_LINES = 10;
  /** The chest slot of Masterwork: the centre of the bottom body row. */
  public static final int CONFIRM_SLOT = ChestMenu.slot(CONFIRM_ROW + 1, GuiFrame.SUBJECT_COLUMN);
  /** The body columns of the perk, the levels, the mutation notice and the permanence notice on the top row. */
  public static final int PERK_COLUMN = 2;
  public static final int LEVELS_COLUMN = 3;
  public static final int MUTATION_COLUMN = 5;
  public static final int PERMANENT_COLUMN = 6;
  private static final Id PERK = Id.minecraft("nether_star");
  private static final Id LEVELS = Id.minecraft("experience_bottle");
  private static final Id NO_MUTATION = Id.minecraft("barrier");
  private static final Id PERMANENT = Id.minecraft("bedrock");
  private static final String ARROW = " \u00bb ";
  private static final Id TEMPLATE = Id.minecraft("netherite_upgrade_smithing_template");
  private static final Look FALLBACK = look("gray", "black", null, null);
  private static final Map<Id, Look> LOOKS = Map.ofEntries(
      Map.entry(Id.adapt("agility"), look("white", "light_blue", "leather_boots", "feather")),
      Map.entry(Id.adapt("architect"), look("light_gray", "brown", "bricks", "oak_planks")),
      Map.entry(Id.adapt("axes"), look("brown", "green", "iron_axe", "oak_log")),
      Map.entry(Id.adapt("blocking"), look("brown", "light_gray", "shield", "iron_ingot")),
      Map.entry(Id.adapt("brewing"), look("magenta", "purple", "glass_bottle", "blaze_powder")),
      Map.entry(Id.adapt("chronos"), look("yellow", "orange", "clock", "repeater")),
      Map.entry(Id.adapt("crafting"), look("brown", "gray", "crafting_table", "string")),
      Map.entry(Id.adapt("discovery"), look("yellow", "brown", "map", "spyglass")),
      Map.entry(Id.adapt("enchanting"), look("purple", "blue", "enchanted_book", "lapis_lazuli")),
      Map.entry(Id.adapt("excavation"), look("brown", "gray", "iron_shovel", "flint")),
      Map.entry(Id.adapt("golemancy"), look("gray", "light_gray", "carved_pumpkin", "iron_ingot")),
      Map.entry(Id.adapt("herbalism"), look("green", "lime", "wheat", "bone_meal")),
      Map.entry(Id.adapt("hunter"), look("red", "black", "bone", "rabbit_hide")),
      Map.entry(Id.adapt("kinetics"), look("gray", "cyan", "piston", "slime_ball")),
      Map.entry(Id.adapt("nether"), look("orange", "red", "blaze_rod", "magma_cream")),
      Map.entry(Id.adapt("pickaxe"), look("gray", "light_blue", "iron_pickaxe", "diamond")),
      Map.entry(Id.adapt("ranged"), look("brown", "white", "bow", "arrow")),
      Map.entry(Id.adapt("rift"), look("purple", "black", "ender_pearl", "ender_eye")),
      Map.entry(Id.adapt("seaborne"), look("blue", "cyan", "prismarine_shard", "nautilus_shell")),
      Map.entry(Id.adapt("stealth"), look("black", "gray", "phantom_membrane", "gold_nugget")),
      Map.entry(Id.adapt("swords"), look("light_gray", "white", "iron_sword", "iron_ingot")),
      Map.entry(Id.adapt("taming"), look("brown", "yellow", "lead", "saddle")),
      Map.entry(Id.adapt("tragoul"), look("red", "black", "bone", "nether_wart")),
      Map.entry(Id.adapt("unarmed"), look("white", "red", "leather", "white_wool")));

  private MasterworkRitual() {
  }

  /** Opens the skill's masterwork screen on its first page of gains; Back returns to the skill's page. */
  public static void open(PlayerRef player, Skill<?> skill) {
    open(player, skill, 0);
  }

  private static void open(PlayerRef player, Skill<?> skill, int page) {
    if (!AdaptApi.scheduler().isTickThread()) {
      AdaptApi.scheduler().runEntity(player, () -> open(player, skill, page));
      return;
    }
    AdaptCore core = AdaptCore.current();
    AdaptPlayer adaptPlayer = core == null || core.getAdaptServer() == null ? null : core.getAdaptServer().getPlayer(player);
    if (adaptPlayer == null) {
      return;
    }
    PlayerData data = adaptPlayer.getData();
    MasterworkGains gains = MasterworkSummary.of(skill, data);
    Look look = LOOKS.getOrDefault(skill.getId(), FALLBACK);
    MenuSounds.play(player, MenuSounds.Action.OPEN);
    GuiWindow window = new GuiWindow(player);
    GuiFrame.apply(window, "masterwork/" + SkillHost.lineKey(skill), BODY_ROWS);
    window.setLayout(MenuLayout.GRID).setTheme(skill.getId());
    GuiFrame.subject(window, SkillCards.icon("masterwork-skill", skill)
        .setName(SkillHost.of(skill).masterworkDisplayName(0))
        .setEnchanted(true)
        .setRole(MenuRole.HEADER));
    for (int column = 0; column < GuiFrame.COLUMNS; column++) {
      Id top = pane(look, SUMMARY_ROW, column);
      if (top != null) {
        GuiFrame.body(window, SUMMARY_ROW, column, decoration("masterwork-frame", top));
      }
      if (column != GuiFrame.SUBJECT_COLUMN) {
        GuiFrame.body(window, CONFIRM_ROW, column, decoration("masterwork-frame", pane(look, CONFIRM_ROW, column)));
      }
    }
    if (look.left() != null) {
      GuiFrame.body(window, SUMMARY_ROW, 1, decoration("masterwork-tool", look.left()));
      GuiFrame.body(window, SUMMARY_ROW, 7, decoration("masterwork-tool", look.right()));
    }
    GuiFrame.body(window, SUMMARY_ROW, PERK_COLUMN, GuiTheme.element("masterwork-perk", PERK, "gui", "masterwork", "perk")
        .setName(TextFormat.GOLD + AdaptLanguage.text(MasterworkMessages.PERK))
        .addLore(TextFormat.YELLOW + gains.perk())
        .setRole(MenuRole.INFO));
    GuiFrame.body(window, SUMMARY_ROW, LEVELS_COLUMN, levels(gains));
    GuiFrame.body(window, SUMMARY_ROW, MUTATION_COLUMN, GuiTheme.element("masterwork-no-mutation", NO_MUTATION, "gui", "masterwork", "no_mutation")
        .setName(TextFormat.RED + AdaptLanguage.text(MasterworkMessages.NO_MUTATION))
        .setRole(MenuRole.INFO));
    GuiFrame.body(window, SUMMARY_ROW, PERMANENT_COLUMN, GuiTheme.element("masterwork-permanent", PERMANENT, "gui", "masterwork", "permanent")
        .setName(TextFormat.RED + AdaptLanguage.text(MutationMessages.PERMANENT))
        .setRole(MenuRole.INFO));
    GuiFrame.Layout<MasterworkGains.Row> layout = GuiFrame.grid(gains.rows(), GAIN_WIDTH, GAIN_ROWS);
    int shown = Math.max(0, Math.min(page, layout.pages().size() - 1));
    if (!layout.pages().isEmpty()) {
      for (GuiFrame.Cell<MasterworkGains.Row> cell : layout.pages().get(shown).cells()) {
        GuiFrame.body(window, cell.row() + 1, cell.column(), gain(skill, cell.item()));
      }
    }
    GuiFrame.pager(window, shown, layout.pages().size(), gains.rows().size(), (int next) -> open(player, skill, next));
    GuiFrame.body(window, CONFIRM_ROW, GuiFrame.SUBJECT_COLUMN, GuiTheme.element("masterwork-confirm", TEMPLATE, "gui", "masterwork", "masterwork")
        .setName(TextFormat.GOLD + SkillHost.MASTERWORK_EMBLEM + " " + AdaptLanguage.text(MasterworkMessages.MASTERWORK))
        .setEnchanted(true)
        .addLore(TextFormat.YELLOW + gains.perk())
        .addLore(levelsLine(gains))
        .addLore(TextFormat.GRAY + AdaptLanguage.text(MasterworkMessages.COST_LEVEL) + " " + TextFormat.WHITE
            + AdaptConfig.get().getMutations().getRequiredSkillLevel())
        .addLore(TextFormat.GRAY + AdaptLanguage.text(MasterworkMessages.COST_KNOWLEDGE) + " " + TextFormat.WHITE + "0")
        .addLore(TextFormat.RED + AdaptLanguage.text(MasterworkMessages.NO_MUTATION))
        .addLore(TextFormat.RED + AdaptLanguage.text(MutationMessages.PERMANENT))
        .setHint(MenuHint.destructive(AdaptLanguage.text(MasterworkMessages.MASTERWORK)))
        .setRole(MenuRole.ACTION)
        .onLeftClick((MenuClick e) -> {
          window.close();
          MasterworkGui.complete(player, skill);
        }));
    GuiFrame.back(window, () -> MasterworkBonuses.open(player, skill));
    window.setTitle(SkillHost.of(skill).masterworkDisplayName(0));
    window.open();
  }

  /** The one line that says what the skill's adaptations get: its groups, or the bonus levels. */
  private static String levelsLine(MasterworkGains gains) {
    if (!gains.groups().isEmpty()) {
      return TextFormat.GRAY + AdaptLanguage.text(MasterworkMessages.GROUPED, untrusted("groups", gains.groupNames()));
    }
    return TextFormat.GRAY + AdaptLanguage.text(MasterworkMessages.BONUS,
        trusted("levels", AdaptConfig.get().getMasterwork().getBonusLevels()));
  }

  /** The levels card: each learned adaptation's level before and after, or each of the skill's groups over its members. */
  private static GuiElement levels(MasterworkGains gains) {
    GuiElement element = GuiTheme.element("masterwork-levels", LEVELS, "gui", "masterwork", "levels");
    if (!gains.groups().isEmpty()) {
      element.setName(TextFormat.GOLD + AdaptLanguage.text(MasterworkMessages.GROUPED, untrusted("groups", gains.groups().size())));
      for (MasterworkGains.Group group : gains.groups()) {
        element.addLore(TextFormat.YELLOW + group.name());
        element.addLore(TextFormat.GRAY + group.listed());
      }
      return element.setRole(MenuRole.INFO);
    }
    element.setName(TextFormat.GOLD + AdaptLanguage.text(MasterworkMessages.BONUS,
        trusted("levels", AdaptConfig.get().getMasterwork().getBonusLevels())));
    int listed = 0;
    for (MasterworkGains.Row row : gains.rows()) {
      if (row.raised() && listed++ < LEVEL_LINES) {
        element.addLore(TextFormat.GRAY + row.name() + " " + change(row));
      }
    }
    if (listed > LEVEL_LINES) {
      element.addLore(TextFormat.DARK_GRAY + "+" + (listed - LEVEL_LINES));
    }
    return element.setCount(Math.max(1, Math.min(64, gains.raised()))).setRole(MenuRole.INFO);
  }

  /** One adaptation's cell: its level before and after when it rises, then what else it gains. */
  private static GuiElement gain(Skill<?> skill, MasterworkGains.Row row) {
    Adaptation<?> adaptation = null;
    for (Adaptation<?> candidate : skill.getAdaptations()) {
      if (candidate.getId().toString().equals(row.adaptationId())) {
        adaptation = candidate;
      }
    }
    CustomModel model = GuiConfig.adaptationModel(row.adaptationId(), adaptation.getIcon().item(),
        AdaptationHost.of(adaptation).getModel(Math.max(1, row.from())));
    GuiElement element = new GuiElement("masterwork-gain").setMaterial(model.material()).setModel(model)
        .setName((row.to() > 0 ? TextFormat.WHITE : TextFormat.GRAY) + row.name())
        .setRole(MenuRole.INFO);
    if (row.to() <= 0) {
      element.addLore(TextFormat.DARK_GRAY + AdaptLanguage.text(MasterworkMessages.WHEN_LEARNED));
    } else if (row.raised()) {
      element.addLore(change(row));
    } else if (!row.gains()) {
      element.addLore(TextFormat.DARK_GRAY + AdaptLanguage.text(MasterworkMessages.NO_GAIN));
    }
    if (!row.text().isEmpty()) {
      element.addLore((row.to() > 0 ? TextFormat.YELLOW : TextFormat.GRAY) + row.text());
    }
    return element;
  }

  /** A level before and after, in numerals, marked when the new one is past the adaptation's max. */
  private static String change(MasterworkGains.Row row) {
    String change = TextFormat.GREEN + MasterworkWords.INSTANCE.numeral(row.from()) + TextFormat.DARK_GRAY + ARROW + TextFormat.GOLD + Form.toRoman(row.to());
    return row.pastMax() ? change + TextFormat.DARK_GRAY + " " + AdaptLanguage.text(MasterworkMessages.PAST_MAX) : change;
  }

  private static GuiElement decoration(String id, Id material) {
    return new GuiElement(id).setMaterial(material).setName(" ").setRole(MenuRole.DECORATION);
  }

  /**
   * The pane at a cell of the top or bottom row: the accent at the ends and, on the top row, the centre; the frame
   * colour along the rest of the bottom row; the top row's other cells hold the cards.
   */
  private static Id pane(Look look, int row, int column) {
    boolean end = column == 0 || column == GuiFrame.COLUMNS - 1;
    if (end || (row == SUMMARY_ROW && column == GuiFrame.SUBJECT_COLUMN)) {
      return look.accent();
    }
    return row == CONFIRM_ROW ? look.frame() : null;
  }

  private static Look look(String frame, String accent, String left, String right) {
    return new Look(Id.minecraft(frame + "_stained_glass_pane"), Id.minecraft(accent + "_stained_glass_pane"),
        left == null ? null : Id.minecraft(left), right == null ? null : Id.minecraft(right));
  }

  private record Look(Id frame, Id accent, Id left, Id right) {
  }
}

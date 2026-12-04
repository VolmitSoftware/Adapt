package art.arcane.adapt.engine.gui;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.engine.component.ComponentHost;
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
import art.arcane.adapt.util.common.inventorygui.GuiElement;
import art.arcane.adapt.util.common.inventorygui.GuiFrame;
import art.arcane.adapt.util.common.inventorygui.GuiTheme;
import art.arcane.adapt.util.common.inventorygui.GuiWindow;
import art.arcane.adapt.util.common.misc.MenuSounds;

import java.util.Map;

/**
 * The masterwork screen of one skill: the skill under its masterwork name in the header, a frame of panes in the
 * skill's colours around two of its tools and Masterwork at the centre, which masterworks on one click.
 */
public final class MasterworkRitual {
  private static final int BODY_ROWS = 3;
  private static final int CENTRE_ROW = 1;
  /** The chest slot of Masterwork: the centre of the body. */
  public static final int CONFIRM_SLOT = ChestMenu.slot(CENTRE_ROW + 1, GuiFrame.SUBJECT_COLUMN);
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

  /** Opens the skill's masterwork screen; Back returns to the skill's page. */
  public static void open(PlayerRef player, Skill<?> skill) {
    if (!AdaptApi.scheduler().isTickThread()) {
      AdaptApi.scheduler().runEntity(player, () -> open(player, skill));
      return;
    }
    Look look = LOOKS.getOrDefault(skill.getId(), FALLBACK);
    MenuSounds.play(player, MenuSounds.Action.OPEN);
    GuiWindow window = new GuiWindow(player);
    GuiFrame.apply(window, "masterwork/" + SkillHost.lineKey(skill), BODY_ROWS);
    window.setLayout(MenuLayout.GRID).setTheme(skill.getId());
    GuiFrame.subject(window, SkillCards.icon("masterwork-skill", skill)
        .setName(SkillHost.of(skill).masterworkDisplayName(0))
        .setEnchanted(true)
        .addLore(MasterworkGui.perkLore(skill))
        .setRole(MenuRole.HEADER));
    for (int row = 0; row < BODY_ROWS; row++) {
      for (int column = 0; column < GuiFrame.COLUMNS; column++) {
        Id pane = pane(look, row, column);
        if (pane != null) {
          GuiFrame.body(window, row, column, new GuiElement("masterwork-frame").setMaterial(pane).setName(" ").setRole(MenuRole.DECORATION));
        }
      }
    }
    if (look.left() != null) {
      GuiFrame.body(window, CENTRE_ROW, 2, new GuiElement("masterwork-tool").setMaterial(look.left()).setName(" ").setRole(MenuRole.DECORATION));
      GuiFrame.body(window, CENTRE_ROW, 6, new GuiElement("masterwork-tool").setMaterial(look.right()).setName(" ").setRole(MenuRole.DECORATION));
    }
    GuiFrame.body(window, CENTRE_ROW, GuiFrame.SUBJECT_COLUMN, GuiTheme.element("masterwork-confirm", TEMPLATE, "gui", "masterwork", "masterwork")
        .setName(TextFormat.GOLD + SkillHost.MASTERWORK_EMBLEM + " " + AdaptLanguage.text(MasterworkMessages.MASTERWORK))
        .setEnchanted(true)
        .addLore(TextFormat.RED + AdaptLanguage.text(MutationMessages.PERMANENT))
        .setHint(MenuHint.destructive(AdaptLanguage.text(MasterworkMessages.MASTERWORK)))
        .setRole(MenuRole.ACTION)
        .onLeftClick((MenuClick e) -> {
          window.close();
          MasterworkGui.complete(player, skill);
        }));
    GuiFrame.back(window, () -> ComponentHost.of(skill).openGui(player));
    window.setTitle(SkillHost.of(skill).masterworkDisplayName(0));
    window.open();
  }

  /**
   * The pane at a body cell: the frame colour along the top and bottom rows and the sides, the accent at the corners and
   * at the centre column of the top and bottom rows; the inner cells stay open.
   */
  private static Id pane(Look look, int row, int column) {
    boolean edgeRow = row != CENTRE_ROW;
    boolean edgeColumn = column == 0 || column == GuiFrame.COLUMNS - 1;
    if (edgeRow && (edgeColumn || column == GuiFrame.SUBJECT_COLUMN)) {
      return look.accent();
    }
    return edgeRow || edgeColumn ? look.frame() : null;
  }

  private static Look look(String frame, String accent, String left, String right) {
    return new Look(Id.minecraft(frame + "_stained_glass_pane"), Id.minecraft(accent + "_stained_glass_pane"),
        left == null ? null : Id.minecraft(left), right == null ? null : Id.minecraft(right));
  }

  private record Look(Id frame, Id accent, Id left, Id right) {
  }
}

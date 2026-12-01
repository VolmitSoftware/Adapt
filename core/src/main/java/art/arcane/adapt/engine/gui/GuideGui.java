package art.arcane.adapt.engine.gui;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.client.view.GuideGate;
import art.arcane.adapt.client.view.GuideView;
import art.arcane.adapt.client.view.GuideViews;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.PlayerViews;
import art.arcane.adapt.client.view.RecipeView;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.GuideMessages;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.inventorygui.GuiElement;
import art.arcane.adapt.util.common.inventorygui.GuiFrame;
import art.arcane.adapt.util.common.inventorygui.GuiTheme;
import art.arcane.adapt.util.common.inventorygui.GuiWindow;
import art.arcane.adapt.util.common.misc.CustomModel;
import art.arcane.adapt.util.common.misc.MenuSounds;

import java.util.List;

/**
 * A skill's guide in chest menus, for players with neither the client mod nor the pack: the index of its pages by
 * section, and each page with its recipes as crafting grids, its steps and rows as rows of items, and its text in the
 * header's tooltip. Locked pages show in the index with the level that unlocks them and do not open.
 */
public final class GuideGui {
  private static final Id BOOK = Id.minecraft("book");
  private static final Id HEADING = Id.minecraft("name_tag");
  private static final Id STEP = Id.minecraft("paper");
  private static final Id ARROW = Id.minecraft("arrow");
  private static final Id CELL = Id.minecraft("light_gray_stained_glass_pane");
  private static final int WRAP = 42;

  private GuideGui() {
  }

  /** The skill page's guide button; null when the skill has no guide. */
  public static GuiElement entry(Skill<?> skill, PlayerRef player) {
    if (skill.getGuide().isEmpty()) {
      return null;
    }
    return GuiTheme.element("guide", BOOK, "gui", "navigation", "guide")
        .setName(TextFormat.WHITE + AdaptLanguage.text(GuideMessages.TITLE))
        .setRole(MenuRole.NAVIGATION)
        .onLeftClick((MenuClick click) -> open(player, skill, ""));
  }

  /** Opens page {@code pageId} of {@code skill}'s guide, or its index when {@code pageId} is empty or not open to the player. */
  public static void open(PlayerRef player, Skill<?> skill, String pageId) {
    if (!AdaptApi.scheduler().isTickThread()) {
      AdaptApi.scheduler().runEntity(player, () -> open(player, skill, pageId));
      return;
    }
    Reader reader = reader(player, skill);
    if (reader == null) {
      return;
    }
    GuideView.Entry entry = GuideMenus.openable(reader.guide(), reader.view(), pageId);
    if (entry == null) {
      index(reader, 0);
    } else {
      page(reader, entry, 0, 0);
    }
  }

  private static Reader reader(PlayerRef player, Skill<?> skill) {
    AdaptCore core = AdaptCore.current();
    AdaptServer server = core == null ? null : core.getAdaptServer();
    AdaptPlayer adaptPlayer = server == null || player == null ? null : server.getOnlineAdaptPlayer(player.uuid());
    if (adaptPlayer == null || !adaptPlayer.isRuntimeReady()) {
      return null;
    }
    SkillRegistry registry = server.getSkillRegistry();
    String skillId = SkillHost.lineKey(skill);
    for (GuideView guide : GuideViews.build(registry, player.uuid())) {
      if (guide.skillId().equals(skillId)) {
        return new Reader(player, skill, guide, PlayerViews.build(registry, adaptPlayer));
      }
    }
    return null;
  }

  private static void index(Reader reader, int page) {
    PlayerRef player = reader.player();
    MenuSounds.play(player, MenuSounds.Action.OPEN);
    GuideMenus.Index index = GuideMenus.index(reader.guide(), reader.view());
    GuiFrame.Layout<GuideMenus.Listed> layout = index.layout();
    int current = layout.clampedPage(page);
    GuiWindow window = window(reader, layout.bodyRows());
    GuiFrame.subject(window, SkillCards.icon("guide-skill", reader.skill()).setRole(MenuRole.HEADER));
    GuiFrame.body(window, layout.page(current), (GuiFrame.Cell<GuideMenus.Listed> cell) -> cell.heading()
        ? heading("guide-section", reader.skill(), index.sections().get(cell.group()))
        : listed(reader, cell.item(), current));
    GuiFrame.back(window, () -> ComponentHost.of(reader.skill()).openGui(player));
    GuiFrame.pager(window, current, layout.pageCount(), GuideGate.shown(reader.guide(), reader.view()).size(), (int target) -> index(reader, target));
    window.setTitle(AdaptLanguage.text(GuideMessages.TITLE));
    window.open();
  }

  private static GuiElement listed(Reader reader, GuideMenus.Listed listed, int indexPage) {
    GuideView.Entry entry = listed.entry();
    GuiElement element = item("guide-page-" + entry.id(), entry.icon()).setRole(MenuRole.ENTRY);
    if (listed.locked()) {
      return element.setName(TextFormat.DARK_GRAY + entry.title()).addLore(TextFormat.GRAY + entry.unlock());
    }
    return element.setName(TextFormat.WHITE + entry.title())
        .onLeftClick((MenuClick click) -> page(reader, entry, 0, indexPage));
  }

  private static void page(Reader reader, GuideView.Entry entry, int page, int indexPage) {
    MenuSounds.play(reader.player(), MenuSounds.Action.OPEN);
    GuiFrame.Layout<GuideMenus.Piece> layout = GuideMenus.page(entry);
    int current = layout.clampedPage(page);
    GuiWindow window = window(reader, layout.bodyRows());
    GuiElement header = item("guide-page", entry.icon()).setName(TextFormat.WHITE + entry.title()).setRole(MenuRole.HEADER);
    for (String line : GuideMenus.lines(entry)) {
      header.addLore(TextFormat.GRAY + line);
    }
    GuiFrame.subject(window, header);
    GuiFrame.body(window, layout.page(current), (GuiFrame.Cell<GuideMenus.Piece> cell) -> piece(reader.skill(), cell));
    GuiFrame.back(window, () -> index(reader, indexPage));
    GuiFrame.pager(window, current, layout.pageCount(), entry.blocks().size(), (int target) -> page(reader, entry, target, indexPage));
    window.setTitle(entry.title());
    window.open();
  }

  private static GuiWindow window(Reader reader, int bodyRows) {
    GuiWindow window = new GuiWindow(reader.player());
    GuiFrame.apply(window, "guide/" + reader.guide().skillId(), bodyRows);
    window.setLayout(MenuLayout.GRID).setTheme(SkillCards.theme(reader.skill()));
    return window;
  }

  /** The element of one body cell of a guide page or recipe list. */
  static GuiElement piece(Skill<?> skill, GuiFrame.Cell<GuideMenus.Piece> cell) {
    GuideMenus.Piece piece = cell.item();
    String id = "guide-" + cell.row() + "-" + cell.column();
    return switch (piece.kind()) {
      case INGREDIENT -> piece.item().empty()
          ? GuiTheme.element(id, CELL, "gui", "guide", "cell").setName(" ").setRole(MenuRole.DECORATION)
          : item(id, piece.item()).setRole(MenuRole.INFO);
      case ITEM, RESULT, STATION -> item(id, piece.item()).setRole(MenuRole.INFO);
      case ARROW -> GuiTheme.element(id, ARROW, "gui", "guide", "arrow").setName(" ").setRole(MenuRole.DECORATION);
      case STEP -> step(id, piece);
      case LABEL -> heading(id, skill, piece.text());
    };
  }

  /** A step's marker: as many papers as its number, named with the first line of its text and the rest below. */
  private static GuiElement step(String id, GuideMenus.Piece piece) {
    List<String> lines = GuideMenus.wrap(piece.text(), WRAP);
    GuiElement element = GuiTheme.element(id, STEP, "gui", "guide", "step")
        .setName(TextFormat.WHITE + lines.getFirst())
        .setCount(Math.max(1, piece.number()))
        .setRole(MenuRole.INFO);
    for (String line : lines.subList(1, lines.size())) {
      element.addLore(TextFormat.WHITE + line);
    }
    return element;
  }

  private static GuiElement heading(String id, Skill<?> skill, String text) {
    return GuiTheme.element(id, HEADING, "gui", "navigation", "group")
        .setName(SkillHost.legacyColor(skill.getColor()) + text)
        .setRole(MenuRole.INFO);
  }

  /** {@code item} as its slot shows it: its material wearing its look, its count, and its own name when it has one. */
  private static GuiElement item(String id, RecipeView.Item item) {
    Id material = Id.parse(item.icon().itemId());
    GuiElement element = new GuiElement(id).setMaterial(material).setCount(Math.max(1, item.count()));
    if (item.icon().customModelData() > 0) {
      element.setModel(new CustomModel(material, item.icon().customModelData(), null, null));
    }
    if (!item.name().isEmpty()) {
      element.setName(TextFormat.WHITE + item.name());
    }
    return element;
  }

  /** What one guide window is built from: the viewer, the skill, its guide and the viewer's levels. */
  private record Reader(PlayerRef player, Skill<?> skill, GuideView guide, PlayerView view) {
  }
}

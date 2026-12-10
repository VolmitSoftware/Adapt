package art.arcane.adapt.pack.screen;

import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.protocol.TileRole;
import art.arcane.adapt.client.theme.SkillInk;
import art.arcane.adapt.client.view.GuideGate;
import art.arcane.adapt.client.view.GuideView;
import art.arcane.adapt.client.view.RecipeView;
import art.arcane.adapt.client.view.SkillView;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.MarkupPort;
import art.arcane.adapt.localization.catalog.GuideMessages;
import art.arcane.adapt.pack.layout.Card;
import art.arcane.adapt.pack.layout.PackArt;
import art.arcane.adapt.pack.layout.PackGrid;
import art.arcane.adapt.pack.layout.TextSpec;
import art.arcane.adapt.pack.surface.PackSlot;
import art.arcane.adapt.pack.text.LegacyText;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.MenuAction;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuIcon;
import art.arcane.adapt.platform.menu.MenuMeta;
import art.arcane.adapt.util.common.misc.MenuSounds;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A skill's guide for pack viewers, in the skill's kit. The index lists the pages the player sees as the panel list
 * pages do, under their sections, a locked page faint with what unlocks it and not opening. A page shows its title and
 * then its blocks top to bottom on the body rows (see {@link GuideFlow}): text lines, recipes drawn as the adaptation
 * page draws them, steps as their text over a row of tiles with the arrow and result, and labelled rows of items; a
 * locked page opened by route shows only what unlocks it. Back goes from a page to the index and from the index to the
 * skill.
 */
final class PackGuideScreen {
  static final String INDEX = PackPanelPage.LIST + PackPanelPage.WIDE;
  static final String SCREEN = "guide";
  /** The first slot of each body row of a page. */
  static final String ROWS = "guide.rows";
  static final String LINE = "guide.line";
  static final String LABEL = "guide.label";
  static final String LABEL_TWO = "guide.label.two";
  /**
   * The body row columns: a recipe's station block at {@link #STATION}, a recipe grid's and a step's items from
   * {@link #GRID}, results at {@link #RESULT}, a row's items from {@link #ITEMS}.
   */
  static final int STATION = 0;
  static final int GRID = 1;
  static final int RESULT = 6;
  static final int ITEMS = 5;

  private PackGuideScreen() {
  }

  static PackPage render(PackFrame frame) {
    PackViewer state = frame.state();
    SkillView skill = frame.catalog().skill(state.skillId);
    GuideView guide = skill == null || !frame.player().access().canOpen(skill.id()) ? null
        : frame.screens().views().skillGuide(frame.viewer(), skill.id());
    if (guide == null) {
      return null;
    }
    if (state.guidePage.isEmpty()) {
      return index(frame, skill, guide);
    }
    GuideView.Entry entry = entry(guide, state.guidePage);
    GuideGate.State gate = entry == null ? GuideGate.State.HIDDEN : GuideGate.state(entry, frame.player());
    return gate == GuideGate.State.HIDDEN ? null : page(frame, skill, entry, gate == GuideGate.State.LOCKED);
  }

  /** The page {@code pageId} of {@code guide}, or null. */
  static GuideView.Entry entry(GuideView guide, String pageId) {
    for (GuideView.Entry entry : guide.entries()) {
      if (entry.id().equals(pageId)) {
        return entry;
      }
    }
    return null;
  }

  private static PackPage index(PackFrame frame, SkillView skill, GuideView guide) {
    PackScreens screens = frame.screens();
    PlayerRef viewer = frame.viewer();
    int ink = SkillInk.of(skill.color());
    String title = AdaptLanguage.text(GuideMessages.TITLE);
    PageBuilder page = frame.page(INDEX, skill.id(), 0, List.of(skill.name(), title));
    boolean titled = page.name("title", PackLabels.coloured(ink, title)).placed();
    page.put(page.layout().slot("icon"), PageBuilder.icon(skill.icon(), PackLabels.coloured(ink, skill.name()),
        titled ? List.of() : List.of(PackLabels.GREY + title)), null, page.resources().icon(skill.icon(), page.kit(), false));
    List<PanelRows.Cell> cells = new PanelRows(null, List.of(), rows(frame, skill, guide), null, Map.of(), false).cells();
    List<List<PanelRows.Cell>> leaves = leaves(cells, page.layout().cards().size(), gap(page.layout().cards()));
    int leaf = Math.min(frame.state().page, leaves.size() - 1);
    PackPanelPage.list(page, leaves.get(leaf), null);
    page.foot((MenuClick click) -> screens.back(viewer, new Route.Skill(skill.id())), leaf, leaves.size(),
        (int target) -> screens.page(viewer, target), List.of());
    return page.build();
  }

  /** The first card below the gap between the chest rows and the inventory rows, or -1 when the cards do not cross it. */
  static int gap(List<Card> cards) {
    for (int card = 1; card < cards.size(); card++) {
      if (Card.gap(cards.get(card - 1), cards.get(card))) {
        return card;
      }
    }
    return -1;
  }

  /**
   * The index's cells on leaves of {@code lines} places in one column (an empty place is null). A heading never takes a
   * leaf's last place nor the place above the {@code gap} card, so it always sits right over its first row; a leaf that
   * starts inside a section repeats its heading.
   */
  static List<List<PanelRows.Cell>> leaves(List<PanelRows.Cell> cells, int lines, int gap) {
    List<List<PanelRows.Cell>> leaves = new ArrayList<>();
    List<PanelRows.Cell> leaf = new ArrayList<>();
    String section = null;
    for (PanelRows.Cell cell : cells) {
      boolean heading = cell.heading() != null;
      if (heading) {
        section = cell.heading();
        if (leaf.size() == lines - 1 || (gap > 0 && leaf.size() == gap - 1)) {
          leaf.add(null);
        }
      }
      if (leaf.size() >= lines) {
        leaves.add(leaf);
        leaf = new ArrayList<>();
        if (!heading && section != null) {
          leaf.add(PanelRows.Cell.heading(section));
        }
      }
      leaf.add(cell);
    }
    leaves.add(leaf);
    return leaves;
  }

  /** One list row per page the player sees: an open page opens on a click, a locked one is faint with its unlock words. */
  static List<PanelRows.Row> rows(PackFrame frame, SkillView skill, GuideView guide) {
    PackScreens screens = frame.screens();
    PlayerRef viewer = frame.viewer();
    List<PanelRows.Row> rows = new ArrayList<>();
    for (Map.Entry<String, List<GuideView.Entry>> section : GuideGate.sections(guide, frame.player()).entrySet()) {
      for (GuideView.Entry entry : section.getValue()) {
        boolean locked = GuideGate.state(entry, frame.player()) == GuideGate.State.LOCKED;
        MenuIcon icon = PageBuilder.stack(entry.icon().icon(), entry.title(), locked ? List.of(PackLabels.GREY + entry.unlock()) : List.of(), 1);
        MenuAction action = locked ? null
            : (MenuClick click) -> screens.guide(viewer, skill.id(), entry.id(), MenuSounds.Action.OPEN);
        MenuMeta meta = MenuMeta.NONE.withSection(section.getKey()).withValue(locked ? entry.unlock() : "");
        rows.add(new PanelRows.Row(-1, new MenuButton(icon, action).withMeta(meta), locked ? TileRole.INFO : TileRole.ENTRY,
            section.getKey()));
      }
    }
    return rows;
  }

  private static PackPage page(PackFrame frame, SkillView skill, GuideView.Entry entry, boolean locked) {
    PackScreens screens = frame.screens();
    PlayerRef viewer = frame.viewer();
    int ink = SkillInk.of(skill.color());
    PageBuilder page = frame.page(SCREEN, skill.id(), 0, List.of(skill.name(), AdaptLanguage.text(GuideMessages.TITLE), entry.title()));
    List<String> unlock = locked ? List.of(PackLabels.GREY + entry.unlock()) : List.of();
    page.put(page.layout().slot("icon"), PageBuilder.stack(entry.icon().icon(), entry.title(), unlock, 1), null,
        page.resources().framed(page.kit()));
    page.name("title", PackLabels.coloured(locked ? PackLabels.FAINT : ink, entry.title()));
    List<PackSlot> rows = page.layout().slots(ROWS);
    TextSpec line = page.layout().text(LINE);
    List<List<GuideFlow.Part>> groups = locked
        ? List.of(List.of(new GuideFlow.Line(PackLabels.coloured(PackLabels.FAINT, entry.unlock()))))
        : GuideFlow.groups(entry.blocks(), ink, (String text) -> wrap(page, line, text));
    List<List<GuideFlow.Placed>> leaves = GuideFlow.leaves(groups, regions(page.resources().layout().grid(), rows));
    int leaf = Math.min(frame.state().page, leaves.size() - 1);
    for (GuideFlow.Placed placed : leaves.get(leaf)) {
      draw(page, rows, placed);
    }
    page.foot((MenuClick click) -> screens.guide(viewer, skill.id(), "", MenuSounds.Action.BACK), leaf, leaves.size(),
        (int target) -> screens.page(viewer, target), List.of());
    return page.build();
  }

  private static List<String> wrap(PageBuilder page, TextSpec spec, String text) {
    String plain = LegacyText.plain(MarkupPort.current().legacy(text)).replaceAll("\\s+", " ").trim();
    return spec == null || plain.isEmpty() ? List.of() : page.resources().metrics().wrapWords(plain, spec.width());
  }

  /** How many of {@code rows} run on from each other a slot pitch apart, for each run in order. */
  static List<Integer> regions(PackGrid grid, List<PackSlot> rows) {
    List<Integer> regions = new ArrayList<>();
    for (int index = 0; index < rows.size(); index++) {
      if (index == 0 || grid.y(rows.get(index)) - grid.y(rows.get(index - 1)) != grid.pitch()) {
        regions.add(0);
      }
      regions.set(regions.size() - 1, regions.get(regions.size() - 1) + 1);
    }
    return regions;
  }

  private static void draw(PageBuilder page, List<PackSlot> rows, GuideFlow.Placed placed) {
    PackGrid grid = page.resources().layout().grid();
    PackSlot first = rows.get(placed.line() / 2);
    int x = grid.x(first);
    int y = grid.y(first);
    switch (placed.part()) {
      case GuideFlow.Line text -> {
        TextSpec spec = page.layout().text(LINE);
        page.text(spec == null ? null : spec.moved(x, y + ((placed.line() % 2) * spec.pitch(page.resources().metrics().lineHeight()))),
            text.markup());
      }
      case GuideFlow.Recipe recipe -> {
        List<PackSlot> cells = new ArrayList<>(9);
        for (int row = 0; row < 3; row++) {
          for (int column = 0; column < 3; column++) {
            cells.add(column(rows.get((placed.line() / 2) + row), GRID + column));
          }
        }
        PackSlot middle = rows.get((placed.line() / 2) + 1);
        PackAdaptationScreen.recipe(page, cells, column(middle, RESULT), column(middle, STATION), List.of(recipe.recipe()), Integer.MAX_VALUE);
      }
      case GuideFlow.Items items -> {
        tiles(page, first, GRID, items.items());
        if (!items.result().empty()) {
          PackSlot result = column(first, RESULT);
          page.face(PackArt.TILE_SELECTED, result);
          page.paint(PackArt.arrow(y), grid.x(result));
          PackAdaptationScreen.put(page, result, items.result());
        }
      }
      case GuideFlow.Labelled labelled -> {
        if (!labelled.label().isEmpty()) {
          TextSpec one = page.layout().text(LABEL);
          boolean fits = one != null && page.resources().fitsDefaultFont(one, LegacyText.plain(labelled.label()));
          TextSpec spec = fits ? one : page.layout().text(LABEL_TWO);
          page.name(spec == null ? null : spec.moved(x, y), labelled.label());
        }
        tiles(page, first, ITEMS, labelled.items());
      }
    }
  }

  /** {@code items} as real items on tiles from column {@code from} of the row starting at {@code first}, turning through their choices. */
  private static void tiles(PageBuilder page, PackSlot first, int from, List<RecipeView.Item> items) {
    for (int index = 0; index < items.size(); index++) {
      PackSlot slot = column(first, from + index);
      page.face(PackArt.TILE, slot);
      PackAdaptationScreen.put(page, slot, items.get(index));
    }
  }

  /** The slot {@code column} places right of {@code first}, in its area. */
  static PackSlot column(PackSlot first, int column) {
    return first.area() == PackSlot.Area.TOP ? PackSlot.top(first.index() + column) : PackSlot.lower(first.index() + column);
  }
}

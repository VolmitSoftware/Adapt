package art.arcane.adapt.pack.screen;

import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.theme.SkillInk;
import art.arcane.adapt.client.view.CatalogIndex;
import art.arcane.adapt.client.view.MasterworkGains;
import art.arcane.adapt.client.view.MasterworkPage;
import art.arcane.adapt.client.view.MasterworkState;
import art.arcane.adapt.client.view.MasterworkView;
import art.arcane.adapt.client.view.SkillView;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.engine.gui.MasterworkWords;
import art.arcane.adapt.localization.MarkupPort;
import art.arcane.adapt.localization.catalog.GuiMessages;
import art.arcane.adapt.localization.catalog.MasterworkMessages;
import art.arcane.adapt.localization.catalog.MutationMessages;
import art.arcane.adapt.pack.layout.PackArt;
import art.arcane.adapt.pack.layout.PackGrid;
import art.arcane.adapt.pack.layout.TextSpec;
import art.arcane.adapt.pack.surface.PackSlot;
import art.arcane.adapt.pack.text.Align;
import art.arcane.adapt.pack.text.LegacyText;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.MenuAction;
import art.arcane.adapt.platform.menu.MenuClick;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;

/**
 * What masterworking a skill gives this viewer, before and after they do: the sections of {@link MasterworkPage} top to
 * bottom on the guide page's rows. A section is a heading over its entries; an entry is its icon on a tile at the head
 * of a row, as the mutation page shows what a skill brings, with its name and value beside it and its lines under
 * them, and everything it says in the icon's tooltip. It runs on to further leaves. Every leaf keeps its last two
 * rows: that it closes mutation and cannot be undone, over the action. The action is Masterwork while the skill is
 * offered, which masterworks on one click; the level it needs below that; Masterworked once done, and in debug mode
 * the undo, which takes a second click. Back returns to the skill. A mutated skill shows its own page instead.
 */
final class PackMasterworkScreen {
  /** The columns of the action button on its row. */
  static final int BUTTON_FROM = 3;
  static final int BUTTON_SLOTS = 3;
  /** The control name of the armed undo. */
  static final String UNDO = "unmasterwork";
  /** The rows every leaf keeps under its lines: the cost, the two warnings, and the button. */
  private static final int KEPT_ROWS = 3;
  /** The body lines the cost and the warnings take over the button. */
  private static final int KEPT_LINES = 3;
  private static final int ROW_LINES = 2;
  /** Pixels between an entry's icon tile and its text. */
  private static final int ICON_GAP = 2;

  private PackMasterworkScreen() {
  }

  static PackPage render(PackFrame frame) {
    PackViewer state = frame.state();
    SkillView skill = frame.catalog().skill(state.skillId);
    if (skill == null || !frame.player().access().canOpen(skill.id())) {
      return null;
    }
    MasterworkState standing = PackSkillScreen.masterwork(CatalogIndex.line(frame.player(), skill.id()));
    if (standing == MasterworkState.HIDDEN || standing == MasterworkState.MUTATED) {
      String notice = state.notice;
      state.go(PackViewer.Screen.SKILL);
      state.notice = notice;
      return PackSkillScreen.render(frame);
    }
    PackScreens screens = frame.screens();
    PlayerRef viewer = frame.viewer();
    MasterworkView rules = frame.catalog().catalog().masterwork();
    MasterworkGains gains = MasterworkGains.of(skill, rules, frame.player().adaptationLevels());
    List<MasterworkPage.Section> sections = MasterworkPage.of(gains, MasterworkWords.INSTANCE, standing == MasterworkState.MASTERWORKED,
        rules.requiredLevel());
    String title = AdaptLanguage.text(MasterworkMessages.MASTERWORK);
    PageBuilder page = frame.page(PackGuideScreen.SCREEN, skill.id(), 0, List.of(skill.name(), title));
    int ink = SkillInk.of(skill.color());
    page.put(page.layout().slot("icon"), PageBuilder.icon(skill.icon(), PackLabels.coloured(ink, skill.name()), List.of()), null,
        page.resources().icon(skill.icon(), page.kit(), false));
    page.name("title", PackLabels.coloured(PackLabels.GOLD_INK, title));
    List<PackSlot> rows = page.layout().slots(PackGuideScreen.ROWS);
    TextSpec line = page.layout().text(PackGuideScreen.LINE);
    if (line == null || rows.size() <= KEPT_ROWS) {
      return null;
    }
    List<List<Placed>> leaves = leaves(blocks(page, line, sections, ink), (rows.size() - KEPT_ROWS) * ROW_LINES);
    int leaf = Math.min(state.page, leaves.size() - 1);
    Set<String> adaptations = new HashSet<>();
    for (MasterworkPage.Section section : sections) {
      if (section.kind() == MasterworkPage.Kind.LEVELS || section.kind() == MasterworkPage.Kind.WHEN_LEARNED) {
        for (MasterworkPage.Entry entry : section.entries()) {
          adaptations.add(entry.id());
        }
      }
    }
    for (Placed placed : leaves.get(leaf)) {
      MasterworkPage.Entry entry = placed.entry();
      draw(page, rows, line, placed, ink, entry == null || !adaptations.contains(entry.id()) ? null
          : (MenuClick click) -> screens.route(viewer, new Route.Adaptation(entry.id())));
    }
    int kept = ((rows.size() - 1) * ROW_LINES) - KEPT_LINES;
    for (String term : terms(sections, standing != MasterworkState.MASTERWORKED)) {
      write(page, rows, line, kept++, term);
    }
    action(frame, page, rows.get(rows.size() - 1), skill, standing, rules);
    page.foot((MenuClick click) -> screens.back(viewer, new Route.Skill(skill.id())), leaf, leaves.size(),
        (int target) -> screens.page(viewer, target), List.of());
    return page.build();
  }

  /**
   * The lines over the button, {@link #KEPT_LINES} at most: with {@code priced} what masterworking costs on one line,
   * then each thing it closes off.
   */
  static List<String> terms(List<MasterworkPage.Section> sections, boolean priced) {
    List<String> lines = new ArrayList<>(KEPT_LINES);
    for (MasterworkPage.Section section : sections) {
      if (section.kind() == MasterworkPage.Kind.COST && priced) {
        List<String> parts = new ArrayList<>(section.entries().size());
        for (MasterworkPage.Entry entry : section.entries()) {
          parts.add(entry.name() + " " + entry.value());
        }
        lines.add(PackLabels.coloured(PackLabels.FAINT, section.heading() + ": " + String.join(", ", parts)));
      } else if (section.kind() == MasterworkPage.Kind.CLOSES) {
        for (MasterworkPage.Entry entry : section.entries()) {
          lines.add(PackLabels.coloured(PackLabels.WINE, entry.name()));
        }
      }
    }
    return lines.size() > KEPT_LINES ? lines.subList(0, KEPT_LINES) : lines;
  }

  /** A heading, or an entry with the text lines beside and under its icon: at least the two of its icon's row. */
  record Block(MasterworkPage.Entry entry, List<String> lines) {
    Block {
      lines = List.copyOf(lines);
    }

    boolean heading() {
      return entry == null;
    }
  }

  /** One text line of a leaf at body line {@code line}; {@code entry} is set on the line an entry's icon heads. */
  record Placed(int line, String markup, MasterworkPage.Entry entry, boolean indented) {
  }

  /**
   * Every section but what the masterwork closes off: its heading in gold, then each entry's name and value over its
   * lines, wrapped to the width beside the icon.
   */
  static List<Block> blocks(PageBuilder page, TextSpec spec, List<MasterworkPage.Section> sections, int ink) {
    int width = Math.max(1, spec.width() - page.resources().layout().grid().pitch() - ICON_GAP);
    List<Block> blocks = new ArrayList<>();
    for (MasterworkPage.Section section : sections) {
      if (section.kind() == MasterworkPage.Kind.CLOSES || section.kind() == MasterworkPage.Kind.COST) {
        continue;
      }
      blocks.add(new Block(null, List.of(PackLabels.coloured(PackLabels.GOLD_INK, section.heading()))));
      for (MasterworkPage.Entry entry : section.entries()) {
        List<String> lines = new ArrayList<>(named(page, width, entry.tone() == MasterworkPage.Tone.GAIN ? ink : PackLabels.FAINT,
            entry.name(), entry.value()));
        for (String text : entry.lines()) {
          lines.addAll(wrap(page, width, text));
        }
        while (lines.size() < ROW_LINES) {
          lines.add("");
        }
        blocks.add(new Block(entry, lines));
      }
    }
    return blocks;
  }

  /**
   * "{@code name}: {@code text}", or the name alone without a text, wrapped to {@code width}, the name in {@code ink}
   * where it leads the first line. A text that fits a line of its own goes whole under the name when both do not fit one.
   */
  private static List<String> named(PageBuilder page, int width, int ink, String name, String text) {
    String lead = text.isEmpty() ? name : name + ":";
    List<String> wrapped = wrap(page, width, text.isEmpty() ? lead : lead + " " + text);
    List<String> own = wrapped.size() > 1 && !text.isEmpty() ? wrap(page, width, text) : List.of();
    if (own.size() == 1 && wrap(page, width, lead).size() == 1) {
      wrapped = List.of(lead, own.get(0));
    }
    List<String> lines = new ArrayList<>(wrapped.size());
    for (int index = 0; index < wrapped.size(); index++) {
      String line = wrapped.get(index);
      lines.add(index == 0 && line.startsWith(lead)
          ? PackLabels.coloured(ink, lead) + PackLabels.coloured(PackLabels.INK, line.substring(lead.length())) : line);
    }
    return lines;
  }

  private static List<String> wrap(PageBuilder page, int width, String text) {
    String plain = LegacyText.plain(MarkupPort.current().legacy(text)).replaceAll("\\s+", " ").trim();
    return plain.isEmpty() ? List.of() : page.resources().metrics().wrapWords(plain, width);
  }

  /**
   * {@code blocks} on leaves of {@code size} body lines, two lines to a row. An entry opens a row, so its icon heads
   * it, and stays whole on its leaf; one longer than a leaf is cut to it, its tooltip keeping the rest. A heading
   * takes the half row above its first entry and never ends a leaf. Always one leaf at least.
   */
  static List<List<Placed>> leaves(List<Block> blocks, int size) {
    List<List<Placed>> leaves = new ArrayList<>();
    List<Placed> leaf = new ArrayList<>();
    int cursor = 0;
    for (int index = 0; index < blocks.size(); index++) {
      Block block = blocks.get(index);
      if (block.heading()) {
        int at = cursor % ROW_LINES == 0 ? cursor + ROW_LINES - 1 : cursor;
        int next = index + 1 < blocks.size() && !blocks.get(index + 1).heading() ? Math.min(size, blocks.get(index + 1).lines().size()) : 0;
        if (!leaf.isEmpty() && at + 1 + next > size) {
          leaves.add(leaf);
          leaf = new ArrayList<>();
          at = ROW_LINES - 1;
        }
        leaf.add(new Placed(at, block.lines().get(0), null, false));
        cursor = at + 1;
        continue;
      }
      int start = cursor + (cursor % ROW_LINES);
      int count = Math.min(size, block.lines().size());
      if (!leaf.isEmpty() && start + count > size) {
        leaves.add(leaf);
        leaf = new ArrayList<>();
        start = 0;
      }
      for (int line = 0; line < count; line++) {
        leaf.add(new Placed(start + line, block.lines().get(line), line == 0 ? block.entry() : null, true));
      }
      cursor = start + count;
    }
    leaves.add(leaf);
    return leaves;
  }

  /** One placed line: its text, beside the icon column when indented, and on an entry's first line its icon on a tile. */
  private static void draw(PageBuilder page, List<PackSlot> rows, TextSpec spec, Placed placed, int ink, MenuAction open) {
    PackGrid grid = page.resources().layout().grid();
    PackSlot row = rows.get(placed.line() / ROW_LINES);
    MasterworkPage.Entry entry = placed.entry();
    if (entry != null) {
      List<String> lore = new ArrayList<>();
      if (!entry.value().isEmpty()) {
        lore.add(PackLabels.coloured(entry.tone() == MasterworkPage.Tone.GAIN ? PackLabels.GOLD_INK : PackLabels.FAINT, entry.value()));
      }
      for (String line : entry.lines()) {
        lore.addAll(PackLabels.described(line));
      }
      page.face(PackArt.TILE, row);
      page.put(row, PageBuilder.icon(entry.icon(), PackLabels.coloured(entry.tone() == MasterworkPage.Tone.GAIN ? ink : PackLabels.FAINT, entry.name()), lore),
          open, page.resources().icon(entry.icon(), page.kit(), entry.tone() != MasterworkPage.Tone.GAIN));
    }
    if (placed.markup().isEmpty()) {
      return;
    }
    int indent = placed.indented() ? grid.pitch() + ICON_GAP : 0;
    TextSpec at = new TextSpec(spec.x() + grid.x(row) + indent,
        spec.y() + grid.y(row) + ((placed.line() % ROW_LINES) * spec.pitch(page.resources().metrics().lineHeight())),
        Math.max(1, spec.width() - indent), spec.align(), spec.colour(), spec.lines(), spec.pitch(), spec.top(), spec.breaks());
    page.text(at, placed.markup());
  }

  /** Text line {@code index} of the body, two to a row. */
  private static void write(PageBuilder page, List<PackSlot> rows, TextSpec spec, int index, String markup) {
    if (markup.isEmpty()) {
      return;
    }
    PackGrid grid = page.resources().layout().grid();
    PackSlot row = rows.get(index / ROW_LINES);
    page.text(spec.moved(grid.x(row), grid.y(row) + ((index % ROW_LINES) * spec.pitch(page.resources().metrics().lineHeight()))), markup);
  }

  /** The action on {@code row}: Masterwork, the level it needs, Masterworked, or in debug mode the undo. */
  private static void action(PackFrame frame, PageBuilder page, PackSlot row, SkillView skill, MasterworkState standing,
                             MasterworkView rules) {
    PackScreens screens = frame.screens();
    PlayerRef viewer = frame.viewer();
    PackGrid grid = page.resources().layout().grid();
    List<PackSlot> slots = new ArrayList<>(BUTTON_SLOTS);
    for (int column = 0; column < BUTTON_SLOTS; column++) {
      slots.add(PackGuideScreen.column(row, BUTTON_FROM + column));
    }
    TextSpec label = page.layout().text(PackGuideScreen.LABEL);
    TextSpec spec = label == null ? null
        : new TextSpec(grid.x(slots.get(0)) + 1, grid.y(row) + label.y(), (BUTTON_SLOTS * grid.pitch()) - 2, Align.CENTRE, PackLabels.MOSS);
    boolean undo = standing == MasterworkState.MASTERWORKED && screens.views().unmasterworkOffered(viewer, skill.id());
    if (standing == MasterworkState.AVAILABLE || undo) {
      boolean armed = undo && frame.state().armed(UNDO, screens.now());
      String text = AdaptLanguage.text(!undo ? MasterworkMessages.MASTERWORK
          : armed ? MasterworkMessages.UNMASTERWORK_CONFIRM : MasterworkMessages.UNMASTERWORK);
      page.face(undo ? PackArt.BUTTON : PackArt.BUTTON_PRIMARY, slots.get(0));
      if (spec != null) {
        page.name(spec, text);
      }
      page.group(slots, PageBuilder.named(PackLabels.coloured(undo ? PackLabels.WINE : PackLabels.GOLD_INK, text), undo ? List.of() : List.of(
              PackLabels.RED + AdaptLanguage.text(MasterworkMessages.NO_MUTATION), PackLabels.RED + AdaptLanguage.text(MutationMessages.PERMANENT))),
          undo ? (MenuClick click) -> screens.unmasterwork(viewer, skill.id(), slots.get(0))
              : (MenuClick click) -> screens.masterworkNow(viewer, skill.id()), page.resources().invisible(page.kit()));
      return;
    }
    if (spec != null) {
      page.name(standing == MasterworkState.MASTERWORKED ? spec.coloured(PackLabels.GOLD_INK) : spec.coloured(PackLabels.FAINT),
          standing == MasterworkState.MASTERWORKED ? AdaptLanguage.text(MasterworkMessages.MASTERWORKED)
              : AdaptLanguage.text(GuiMessages.PACK_LEVEL, trusted("level", rules.requiredLevel())));
    }
  }
}

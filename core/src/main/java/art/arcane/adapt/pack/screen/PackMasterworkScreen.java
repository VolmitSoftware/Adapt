package art.arcane.adapt.pack.screen;

import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.theme.SkillInk;
import art.arcane.adapt.client.view.CatalogIndex;
import art.arcane.adapt.client.view.MasterworkGains;
import art.arcane.adapt.client.view.MasteryView;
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
import art.arcane.adapt.pack.text.Placement;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.MenuAction;
import art.arcane.adapt.platform.menu.MenuClick;

import java.util.ArrayList;
import java.util.List;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;

/**
 * What masterworking a skill gives this viewer, before and after they do: the sections of {@link MasterworkPage} top to
 * bottom on the guide page's rows, the Masteries under one heading. A section is a heading over its entries; an entry
 * is one row, its icon on a tile at the head of the row, as the mutation page shows what a skill brings, with its name
 * and value beside it and its first line under them, and everything it says in the icon's tooltip. It runs on to
 * further leaves. Every leaf keeps its last rows: the cost, that it closes mutation and cannot be undone, over the
 * action. The action is Masterwork while the skill is offered, which masterworks on one click; the level it needs below
 * that; Masterworked once done, and in debug mode the undo, which takes a second click. Back returns to the skill. A mutated skill shows its own page instead.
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
  private static final int COLUMNS = 9;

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
    MasterworkGains gains = MasterworkGains.of(skill, rules, frame.player());
    List<MasterworkPage.Section> sections = MasterworkPage.of(gains, MasterworkWords.INSTANCE, standing == MasterworkState.MASTERWORKED,
        rules.requiredLevel());
    String title = AdaptLanguage.text(MasterworkMessages.MASTERWORK);
    PageBuilder page = frame.page(PackGuideScreen.SCREEN, skill.id(), 0, List.of(skill.name(), title));
    int ink = SkillInk.of(skill.color());
    boolean titled = page.name("title", PackLabels.coloured(PackLabels.GOLD_INK, title)).placed();
    page.put(page.layout().slot("icon"), PageBuilder.icon(skill.icon(), PackLabels.coloured(ink, skill.name()),
        titled ? List.of() : List.of(PackLabels.GREY + title)), null, page.resources().icon(skill.icon(), page.kit(), false));
    List<PackSlot> rows = page.layout().slots(PackGuideScreen.ROWS);
    TextSpec line = page.layout().text(PackGuideScreen.LINE);
    if (line == null || rows.size() <= KEPT_ROWS) {
      return null;
    }
    List<List<Placed>> leaves = leaves(blocks(page, line, sections, ink, across(page, rows, line)), (rows.size() - KEPT_ROWS) * ROW_LINES);
    int leaf = Math.min(state.page, leaves.size() - 1);
    String heading = carried(leaves, leaf);
    for (Placed placed : leaves.get(leaf)) {
      Placement drawn = draw(page, rows, line, placed, ink, menu(skill, placed.entry()), click(frame, skill, placed.entry()), heading);
      if (!placed.indented()) {
        heading = drawn.placed() ? null : placed.markup();
      }
    }
    int kept = ((rows.size() - 1) * ROW_LINES) - KEPT_LINES;
    List<String> unplaced = new ArrayList<>();
    for (String term : terms(sections, standing != MasterworkState.MASTERWORKED)) {
      if (!write(page, rows, line, kept++, term).placed()) {
        unplaced.add(term);
      }
    }
    action(frame, page, rows.get(rows.size() - 1), skill, standing, rules, unplaced);
    page.foot((MenuClick click) -> screens.back(viewer, new Route.Skill(skill.id())), leaf, leaves.size(),
        (int target) -> screens.page(viewer, target), List.of());
    return page.build();
  }

  /**
   * How many icons a row holds right of its first slot: as far as the text column runs, and short of the first column
   * the page art takes on any row.
   */
  private static int across(PageBuilder page, List<PackSlot> rows, TextSpec line) {
    int limit = Math.min(COLUMNS - 1 - (rows.get(0).index() % COLUMNS), (line.width() / page.resources().layout().grid().pitch()) - 1);
    List<PackSlot> art = page.layout().slots(PackArt.ART);
    int across = 0;
    while (across < limit) {
      int column = across + 1;
      if (rows.stream().anyMatch((PackSlot row) -> art.contains(PackGuideScreen.column(row, column)))) {
        break;
      }
      across++;
    }
    return Math.max(1, across);
  }

  /** What a click on {@code entry} does: buys the Mastery or capstone it offers, or opens the adaptation it names. */
  private static MenuAction click(PackFrame frame, SkillView skill, MasterworkPage.Entry entry) {
    if (entry == null) {
      return null;
    }
    PackScreens screens = frame.screens();
    PlayerRef viewer = frame.viewer();
    boolean capstone = MasterworkPage.CAPSTONE.equals(entry.id());
    if (menu(skill, entry) != null) {
      return (MenuClick click) -> screens.openMasteryMenu(viewer, skill.id(), entry.id().substring(MasterworkPage.MASTERY.length()));
    }
    if (capstone || entry.id().startsWith(MasterworkPage.MASTERY)) {
      return entry.tone() != MasterworkPage.Tone.OFFER ? null : (MenuClick click) -> screens.buyMastery(viewer, skill.id(),
          capstone ? null : entry.id().substring(MasterworkPage.MASTERY.length()));
    }
    return frame.catalog().adaptation(entry.id()) == null ? null : (MenuClick click) -> screens.route(viewer, new Route.Adaptation(entry.id()));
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

  /**
   * A heading, an entry with the text lines beside and under its icon, or with {@code members} one row of the
   * adaptations a Mastery binds as icons side by side, which stays on the leaf of the Mastery above it.
   */
  record Block(MasterworkPage.Entry entry, List<String> lines, List<MasterworkPage.Entry> members) {
    Block {
      lines = List.copyOf(lines);
      members = List.copyOf(members);
    }

    boolean heading() {
      return entry == null && members.isEmpty();
    }

    boolean member() {
      return !members.isEmpty();
    }
  }

  /**
   * One text line of a leaf at body line {@code line}; {@code entry} is set on the line an entry's icon heads, its icon
   * {@code column} slots right of the row's first.
   */
  record Placed(int line, String markup, MasterworkPage.Entry entry, boolean indented, int column) {
  }

  /**
   * Every section but the cost and what the masterwork closes off: its heading in gold, one heading over every Mastery,
   * then each entry's row. A perk, a Mastery and the capstone say everything they do; a Mastery's adaptations follow it
   * as icons, {@code across} to a row.
   */
  static List<Block> blocks(PageBuilder page, TextSpec spec, List<MasterworkPage.Section> sections, int ink, int across) {
    int width = Math.max(1, spec.width() - page.resources().layout().grid().pitch() - ICON_GAP);
    List<Block> blocks = new ArrayList<>();
    MasterworkPage.Kind last = null;
    for (MasterworkPage.Section section : sections) {
      if (section.kind() == MasterworkPage.Kind.CLOSES || section.kind() == MasterworkPage.Kind.COST) {
        continue;
      }
      if (section.kind() != MasterworkPage.Kind.MASTERY || last != MasterworkPage.Kind.MASTERY) {
        blocks.add(new Block(null, List.of(PackLabels.coloured(PackLabels.GOLD_INK, section.heading())), List.of()));
      }
      last = section.kind();
      List<MasterworkPage.Entry> bound = new ArrayList<>();
      for (MasterworkPage.Entry entry : section.entries()) {
        boolean head = section.kind() == MasterworkPage.Kind.PERK || section.kind() == MasterworkPage.Kind.CAPSTONE
            || entry.id().startsWith(MasterworkPage.MASTERY);
        int tone = switch (entry.tone()) {
          case GAIN -> ink;
          case OFFER -> PackLabels.MOSS;
          case STILL, CLOSED -> PackLabels.FAINT;
        };
        if (section.kind() == MasterworkPage.Kind.MASTERY && !head) {
          bound.add(entry);
          continue;
        }
        blocks.add(new Block(entry, head ? whole(page, width, tone, entry) : row(page, width, tone, entry), List.of()));
      }
      for (int from = 0; from < bound.size(); from += across) {
        blocks.add(new Block(null, List.of("", ""), bound.subList(from, Math.min(bound.size(), from + across))));
      }
    }
    return blocks;
  }

  /**
   * The two lines of {@code entry}'s row, {@code width} wide: its name and value, then its first line; or the name over
   * the value when both do not fit one line. The second line is cut where it runs out of room.
   */
  private static List<String> row(PageBuilder page, int width, int ink, MasterworkPage.Entry entry) {
    List<String> named = named(page, width, ink, entry.name(), entry.value());
    String under = named.size() > 1 ? String.join(" ", named.subList(1, named.size()))
        : entry.lines().isEmpty() ? "" : plain(entry.lines().get(0));
    return List.of(named.isEmpty() ? "" : named.get(0), under);
  }

  /** {@code entry}'s name and value, then everything it says, wrapped to {@code width}: a perk, a Mastery or the capstone. */
  private static List<String> whole(PageBuilder page, int width, int ink, MasterworkPage.Entry entry) {
    List<String> lines = new ArrayList<>(named(page, width, ink, entry.name(), entry.value()));
    for (String line : entry.lines()) {
      lines.addAll(wrap(page, width, line));
    }
    return lines;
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
    String plain = plain(text);
    return plain.isEmpty() ? List.of() : page.resources().metrics().wrapWords(plain, width);
  }

  private static String plain(String text) {
    return LegacyText.plain(MarkupPort.current().legacy(text)).replaceAll("\\s+", " ").trim();
  }

  /**
   * {@code blocks} on leaves of {@code size} body lines, two lines to a row, as many to a leaf as fit. An entry opens a
   * row, so its icon heads it, and stays whole on its leaf, with the members under it when a leaf holds them all. An
   * entry longer than a leaf runs on to the next ones. A heading takes the half row above its first entry and never ends
   * a leaf that has room for an entry. Always one leaf at least.
   */
  static List<List<Placed>> leaves(List<Block> blocks, int size) {
    List<List<Placed>> leaves = new ArrayList<>();
    List<Placed> leaf = new ArrayList<>();
    int cursor = 0;
    for (int index = 0; index < blocks.size(); index++) {
      Block block = blocks.get(index);
      if (block.heading()) {
        int at = cursor % ROW_LINES == 0 ? cursor + ROW_LINES - 1 : cursor;
        boolean entry = index + 1 < blocks.size() && !blocks.get(index + 1).heading();
        int next = entry ? blocks.get(index + 1).lines().size() : 0;
        boolean apart = entry && span(blocks, index + 1, at + 1) > size && span(blocks, index + 1, ROW_LINES) <= size;
        if (!leaf.isEmpty() && (at + 1 + next > size || apart)) {
          leaves.add(leaf);
          leaf = new ArrayList<>();
          at = ROW_LINES - 1;
        }
        leaf.add(new Placed(at, block.lines().get(0), null, false, 0));
        cursor = at + 1;
        continue;
      }
      int start = cursor + (cursor % ROW_LINES);
      int count = block.lines().size();
      boolean led = index > 0 && blocks.get(index - 1).heading();
      boolean apart = !led && !block.member() && span(blocks, index, start) > size && span(blocks, index, 0) <= size;
      boolean runsOn = !block.member() && count > (led ? size - ROW_LINES : size) && start + ROW_LINES <= size;
      if (!leaf.isEmpty() && !runsOn && (start + count > size || apart)) {
        leaves.add(leaf);
        leaf = new ArrayList<>();
        start = 0;
      }
      for (int member = 0; member < block.members().size(); member++) {
        leaf.add(new Placed(start, "", block.members().get(member), true, member + 1));
      }
      for (int line = 0; line < count && !block.member(); line++) {
        if (start + line >= size) {
          leaves.add(leaf);
          leaf = new ArrayList<>();
          start = -line;
        }
        leaf.add(new Placed(start + line, block.lines().get(line), line == 0 ? block.entry() : null, true, 0));
      }
      cursor = start + count;
    }
    leaves.add(leaf);
    return leaves;
  }

  /**
   * The heading that ends the leaf before {@code leaf} when {@code leaf} opens with its entries, else null. A leaf too
   * short for a heading and its entry draws the heading alone, so the entries on the next leaf carry it.
   */
  private static String carried(List<List<Placed>> leaves, int leaf) {
    if (leaf == 0 || leaves.get(leaf).isEmpty() || !leaves.get(leaf).get(0).indented()) {
      return null;
    }
    List<Placed> before = leaves.get(leaf - 1);
    Placed last = before.get(before.size() - 1);
    return last.indented() ? null : last.markup();
  }

  /** The body line after the entry at {@code index} and the members under it, when the entry opens the row at or after {@code cursor}. */
  private static int span(List<Block> blocks, int index, int cursor) {
    int end = cursor + (cursor % ROW_LINES) + blocks.get(index).lines().size();
    for (int following = index + 1; following < blocks.size() && blocks.get(following).member(); following++) {
      end += (end % ROW_LINES) + blocks.get(following).lines().size();
    }
    return end;
  }

  /** The label of the own menu of the bought Mastery {@code entry} names, or null when it is none. */
  static String menu(SkillView skill, MasterworkPage.Entry entry) {
    if (entry == null || entry.tone() != MasterworkPage.Tone.GAIN || !entry.id().startsWith(MasterworkPage.MASTERY)) {
      return null;
    }
    String id = entry.id().substring(MasterworkPage.MASTERY.length());
    for (MasteryView mastery : skill.masteries()) {
      if (mastery.id().equals(id) && !mastery.menu().isEmpty()) {
        return mastery.menu();
      }
    }
    return null;
  }

  /**
   * One placed line: its text, beside the icon column when indented and cut to one line, and on an entry's first line
   * its icon on a tile, whose tooltip leads with {@code heading} when the title could not draw the heading over it.
   */
  private static Placement draw(PageBuilder page, List<PackSlot> rows, TextSpec spec, Placed placed, int ink, String menu, MenuAction open,
                                String heading) {
    PackGrid grid = page.resources().layout().grid();
    PackSlot row = PackGuideScreen.column(rows.get(placed.line() / ROW_LINES), placed.column());
    MasterworkPage.Entry entry = placed.entry();
    if (entry != null) {
      List<String> lore = new ArrayList<>();
      if (heading != null) {
        lore.add(heading);
      }
      if (!entry.value().isEmpty()) {
        lore.add(PackLabels.coloured(entry.tone() == MasterworkPage.Tone.GAIN ? PackLabels.GOLD_INK : PackLabels.FAINT, entry.value()));
      }
      for (String line : entry.lines()) {
        lore.addAll(PackLabels.described(line));
      }
      if (menu != null) {
        lore.add(PackLabels.coloured(PackLabels.GOLD_INK, menu));
      }
      page.face(PackArt.TILE, row);
      page.put(row, PageBuilder.icon(entry.icon(), PackLabels.coloured(entry.tone() == MasterworkPage.Tone.GAIN ? ink : PackLabels.FAINT, entry.name()), lore),
          open, page.resources().icon(entry.icon(), page.kit(), entry.tone() != MasterworkPage.Tone.GAIN));
    }
    if (placed.markup().isEmpty()) {
      return Placement.EMPTY;
    }
    int indent = placed.indented() ? grid.pitch() + ICON_GAP : 0;
    TextSpec at = new TextSpec(spec.x() + grid.x(row) + indent,
        spec.y() + grid.y(row) + ((placed.line() % ROW_LINES) * spec.pitch(page.resources().metrics().lineHeight())),
        Math.max(1, spec.width() - indent), spec.align(), spec.colour(), 1, spec.pitch(), spec.top(), spec.breaks());
    return page.text(at, placed.markup());
  }

  /** Text line {@code index} of the body, two to a row. */
  private static Placement write(PageBuilder page, List<PackSlot> rows, TextSpec spec, int index, String markup) {
    if (markup.isEmpty()) {
      return Placement.EMPTY;
    }
    PackGrid grid = page.resources().layout().grid();
    PackSlot row = rows.get(index / ROW_LINES);
    return page.text(spec.moved(grid.x(row), grid.y(row) + ((index % ROW_LINES) * spec.pitch(page.resources().metrics().lineHeight()))), markup);
  }

  /**
   * The action on {@code row}: Masterwork, the level it needs, Masterworked, or in debug mode the undo. Its tooltip also
   * carries the {@code unplaced} lines over it the title could not draw.
   */
  private static void action(PackFrame frame, PageBuilder page, PackSlot row, SkillView skill, MasterworkState standing,
                             MasterworkView rules, List<String> unplaced) {
    PackScreens screens = frame.screens();
    PlayerRef viewer = frame.viewer();
    List<PackSlot> slots = new ArrayList<>(BUTTON_SLOTS);
    for (int column = 0; column < BUTTON_SLOTS; column++) {
      slots.add(PackGuideScreen.column(row, BUTTON_FROM + column));
    }
    boolean undo = standing == MasterworkState.MASTERWORKED && screens.views().unmasterworkOffered(viewer, skill.id());
    if (standing == MasterworkState.AVAILABLE || undo) {
      boolean armed = undo && frame.state().armed(UNDO, screens.now());
      String text = !undo ? AdaptLanguage.text(MasterworkMessages.MASTERWORK)
          : AdaptLanguage.text(armed ? GuiMessages.PACK_CONFIRM_UNMASTERWORK : GuiMessages.PACK_UNMASTERWORK);
      page.face(undo ? PackArt.BUTTON : PackArt.BUTTON_PRIMARY, slots.get(0));
      label(page, row, slots.get(0), PackLabels.MOSS, text);
      List<String> lore = carry(new ArrayList<>(unplaced), undo ? List.of() : List.of(
          PackLabels.RED + AdaptLanguage.text(MasterworkMessages.NO_MUTATION), PackLabels.RED + AdaptLanguage.text(MutationMessages.PERMANENT)));
      page.group(slots, PageBuilder.named(PackLabels.coloured(undo ? PackLabels.WINE : PackLabels.GOLD_INK, text), lore),
          undo ? (MenuClick click) -> screens.unmasterwork(viewer, skill.id(), slots.get(0))
              : (MenuClick click) -> screens.masterworkNow(viewer, skill.id()), page.resources().invisible(page.kit()));
      return;
    }
    int colour = standing == MasterworkState.MASTERWORKED ? PackLabels.GOLD_INK : PackLabels.FAINT;
    String text = standing == MasterworkState.MASTERWORKED ? AdaptLanguage.text(MasterworkMessages.MASTERWORKED)
        : AdaptLanguage.text(GuiMessages.PACK_LEVEL, trusted("level", rules.requiredLevel()));
    if (!label(page, row, slots.get(0), colour, text).placed() || !unplaced.isEmpty()) {
      page.group(slots, PageBuilder.named(PackLabels.coloured(colour, text), unplaced), null, page.resources().invisible(page.kit()));
    }
  }

  /**
   * The action's {@code text} on its button from {@code first}: on one line where it fits whole, else over the two
   * lines of a two-line guide label.
   */
  private static Placement label(PageBuilder page, PackSlot row, PackSlot first, int colour, String text) {
    TextSpec one = page.layout().text(PackGuideScreen.LABEL);
    TextSpec two = page.layout().text(PackGuideScreen.LABEL_TWO);
    if (one == null || two == null) {
      return Placement.EMPTY;
    }
    PackGrid grid = page.resources().layout().grid();
    int x = grid.x(first) + 1;
    int width = (BUTTON_SLOTS * grid.pitch()) - 2;
    TextSpec spec = new TextSpec(x, grid.y(row) + one.y(), width, Align.CENTRE, colour);
    if (!page.resources().namesWhole(spec, LegacyText.plain(text))) {
      spec = new TextSpec(x, grid.y(row) + two.y(), width, Align.CENTRE, colour, two.lines(), two.pitch(), two.top(), two.breaks());
    }
    return page.name(spec, text);
  }

  /** {@code lore} with each of {@code lines} it does not already say. */
  private static List<String> carry(List<String> lore, List<String> lines) {
    for (String line : lines) {
      String said = plain(line);
      if (lore.stream().noneMatch((String other) -> plain(other).equals(said))) {
        lore.add(line);
      }
    }
    return lore;
  }
}

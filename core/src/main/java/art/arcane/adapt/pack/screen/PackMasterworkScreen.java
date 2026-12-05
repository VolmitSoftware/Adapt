package art.arcane.adapt.pack.screen;

import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.theme.SkillInk;
import art.arcane.adapt.client.view.CatalogIndex;
import art.arcane.adapt.client.view.MasterworkGains;
import art.arcane.adapt.client.view.MasterworkState;
import art.arcane.adapt.client.view.MasterworkView;
import art.arcane.adapt.client.view.SkillView;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.MarkupPort;
import art.arcane.adapt.localization.catalog.MasterworkMessages;
import art.arcane.adapt.localization.catalog.MutationMessages;
import art.arcane.adapt.pack.layout.PackArt;
import art.arcane.adapt.pack.layout.PackGrid;
import art.arcane.adapt.pack.layout.TextSpec;
import art.arcane.adapt.pack.surface.PackSlot;
import art.arcane.adapt.pack.text.Align;
import art.arcane.adapt.pack.text.LegacyText;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.MenuClick;

import java.util.ArrayList;
import java.util.List;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;
import static art.arcane.volmlib.util.localization.MessageArgument.untrusted;

/**
 * What masterworking a skill gives this viewer, before they confirm it: the perk, the levels each learned adaptation
 * moves from and to or the groups its adaptations level in, each adaptation's own gain, then what an unlearned one
 * gains once learned. It reads top to bottom on the guide page's rows and runs on to further leaves. Every leaf keeps
 * its last two rows: that it closes mutation and cannot be undone, over the Masterwork button, which masterworks on one
 * click. Back returns to the skill. A skill that cannot be masterworked right now shows its own page instead.
 */
final class PackMasterworkScreen {
  /** The columns of the Masterwork button on its row. */
  static final int BUTTON_FROM = 3;
  static final int BUTTON_SLOTS = 3;
  /** The rows every leaf keeps under its lines: the two warnings, and the button. */
  private static final int KEPT_ROWS = 2;
  private static final int ROW_LINES = 2;
  private static final String ARROW = " \u00bb ";

  private PackMasterworkScreen() {
  }

  static PackPage render(PackFrame frame) {
    PackViewer state = frame.state();
    SkillView skill = frame.catalog().skill(state.skillId);
    if (skill == null || !frame.player().access().canOpen(skill.id())) {
      return null;
    }
    if (PackSkillScreen.masterwork(CatalogIndex.line(frame.player(), skill.id())) != MasterworkState.AVAILABLE) {
      String notice = state.notice;
      state.go(PackViewer.Screen.SKILL);
      state.notice = notice;
      return PackSkillScreen.render(frame);
    }
    PackScreens screens = frame.screens();
    PlayerRef viewer = frame.viewer();
    MasterworkView rules = frame.catalog().catalog().masterwork();
    MasterworkGains gains = MasterworkGains.of(skill, rules, frame.player().adaptationLevels());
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
    List<List<String>> leaves = leaves(lines(page, line, rules, gains, ink), (rows.size() - KEPT_ROWS) * ROW_LINES);
    int leaf = Math.min(state.page, leaves.size() - 1);
    for (int index = 0; index < leaves.get(leaf).size(); index++) {
      write(page, rows, line, index, leaves.get(leaf).get(index));
    }
    int kept = (rows.size() - KEPT_ROWS) * ROW_LINES;
    write(page, rows, line, kept, PackLabels.coloured(PackLabels.WINE, AdaptLanguage.text(MasterworkMessages.NO_MUTATION)));
    write(page, rows, line, kept + 1, PackLabels.coloured(PackLabels.WINE, AdaptLanguage.text(MutationMessages.PERMANENT)));
    button(frame, page, rows.get(rows.size() - 1), skill, title);
    page.foot((MenuClick click) -> screens.back(viewer, new Route.Skill(skill.id())), leaf, leaves.size(),
        (int target) -> screens.page(viewer, target), List.of());
    return page.build();
  }

  /**
   * Everything the masterwork gives, one text line each, already wrapped to the page: a heading in gold over each part,
   * an empty line between parts.
   */
  static List<String> lines(PageBuilder page, TextSpec spec, MasterworkView rules, MasterworkGains gains, int ink) {
    List<String> lines = new ArrayList<>();
    if (!gains.perk().isEmpty()) {
      lines.add(heading(AdaptLanguage.text(MasterworkMessages.PERK)));
      lines.addAll(wrap(page, spec, gains.perk()));
    }
    List<String> levels = new ArrayList<>();
    if (!gains.groups().isEmpty()) {
      levels.add(heading(AdaptLanguage.text(MasterworkMessages.GROUPED, untrusted("groups", gains.groups().size()))));
      for (MasterworkGains.Group group : gains.groups()) {
        levels.addAll(named(page, spec, ink, group.name(), group.listed()));
      }
    } else if (gains.raised() > 0) {
      levels.add(heading(AdaptLanguage.text(MasterworkMessages.BONUS, trusted("levels", rules.bonusLevels()))));
      for (MasterworkGains.Row row : gains.rows()) {
        if (row.raised()) {
          String change = PackLabels.roman(row.from()) + ARROW + PackLabels.roman(row.to());
          levels.addAll(named(page, spec, ink, row.name(), row.pastMax() ? change + " " + AdaptLanguage.text(MasterworkMessages.PAST_MAX) : change));
        }
      }
    }
    part(lines, levels);
    List<String> learned = new ArrayList<>();
    List<String> unlearned = new ArrayList<>();
    for (MasterworkGains.Row row : gains.rows()) {
      if (!row.text().isEmpty()) {
        (row.learned() ? learned : unlearned).addAll(named(page, spec, ink, row.name(), row.text()));
      }
    }
    part(lines, learned);
    if (!unlearned.isEmpty()) {
      unlearned.add(0, heading(AdaptLanguage.text(MasterworkMessages.WHEN_LEARNED)));
    }
    part(lines, unlearned);
    return lines;
  }

  private static void part(List<String> lines, List<String> part) {
    if (part.isEmpty()) {
      return;
    }
    if (!lines.isEmpty()) {
      lines.add("");
    }
    lines.addAll(part);
  }

  private static String heading(String text) {
    return PackLabels.coloured(PackLabels.GOLD_INK, text);
  }

  /** "{@code name}: {@code text}" wrapped to the page, the name in {@code ink} where it leads the first line. */
  private static List<String> named(PageBuilder page, TextSpec spec, int ink, String name, String text) {
    String lead = name + ":";
    List<String> wrapped = wrap(page, spec, lead + " " + text);
    List<String> lines = new ArrayList<>(wrapped.size());
    for (int index = 0; index < wrapped.size(); index++) {
      String line = wrapped.get(index);
      lines.add(index == 0 && line.startsWith(lead)
          ? PackLabels.coloured(ink, lead) + PackLabels.coloured(PackLabels.INK, line.substring(lead.length())) : line);
    }
    return lines;
  }

  private static List<String> wrap(PageBuilder page, TextSpec spec, String text) {
    String plain = LegacyText.plain(MarkupPort.current().legacy(text)).replaceAll("\\s+", " ").trim();
    return plain.isEmpty() ? List.of() : page.resources().metrics().wrapWords(plain, spec.width());
  }

  /**
   * {@code lines} on leaves of {@code size} lines. A leaf never opens on an empty line, and a heading never takes a
   * leaf's last line, so it always sits over its first entry. Always one leaf at least.
   */
  static List<List<String>> leaves(List<String> lines, int size) {
    List<List<String>> leaves = new ArrayList<>();
    List<String> leaf = new ArrayList<>();
    for (int index = 0; index < lines.size(); index++) {
      String line = lines.get(index);
      boolean opens = index == 0 || lines.get(index - 1).isEmpty();
      if (leaf.size() >= size || (opens && !line.isEmpty() && leaf.size() == size - 1 && index + 1 < lines.size())) {
        leaves.add(leaf);
        leaf = new ArrayList<>();
      }
      if (!line.isEmpty() || !leaf.isEmpty()) {
        leaf.add(line);
      }
    }
    leaves.add(leaf);
    return leaves;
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

  /** The Masterwork button on {@code row}: one click masterworks the skill. */
  private static void button(PackFrame frame, PageBuilder page, PackSlot row, SkillView skill, String label) {
    PackScreens screens = frame.screens();
    PlayerRef viewer = frame.viewer();
    PackGrid grid = page.resources().layout().grid();
    List<PackSlot> slots = new ArrayList<>(BUTTON_SLOTS);
    for (int column = 0; column < BUTTON_SLOTS; column++) {
      slots.add(PackGuideScreen.column(row, BUTTON_FROM + column));
    }
    page.face(PackArt.BUTTON_PRIMARY, slots.get(0));
    TextSpec spec = page.layout().text(PackGuideScreen.LABEL);
    if (spec != null) {
      page.name(new TextSpec(grid.x(slots.get(0)) + 1, grid.y(row) + spec.y(), (BUTTON_SLOTS * grid.pitch()) - 2, Align.CENTRE,
          PackLabels.MOSS), label);
    }
    page.group(slots, PageBuilder.named(PackLabels.coloured(PackLabels.GOLD_INK, label), List.of(
            PackLabels.RED + AdaptLanguage.text(MasterworkMessages.NO_MUTATION), PackLabels.RED + AdaptLanguage.text(MutationMessages.PERMANENT))),
        (MenuClick click) -> screens.masterworkNow(viewer, skill.id()), page.resources().invisible(page.kit()));
  }
}

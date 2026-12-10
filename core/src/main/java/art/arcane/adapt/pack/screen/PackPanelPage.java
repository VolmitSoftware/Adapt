package art.arcane.adapt.pack.screen;

import art.arcane.adapt.client.protocol.TileRole;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.GuiMessages;
import art.arcane.adapt.pack.PackResources;
import art.arcane.adapt.pack.layout.BarSpec;
import art.arcane.adapt.pack.layout.Card;
import art.arcane.adapt.pack.layout.PackArt;
import art.arcane.adapt.pack.layout.ScreenLayout;
import art.arcane.adapt.pack.layout.TextSpec;
import art.arcane.adapt.pack.manifest.PackManifest;
import art.arcane.adapt.pack.surface.PackSlot;
import art.arcane.adapt.pack.surface.SlotLook;
import art.arcane.adapt.pack.text.LegacyText;
import art.arcane.adapt.pack.text.Placement;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuAction;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuIcon;
import art.arcane.adapt.platform.menu.MenuSession;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * A list or form menu on its skill's kit page, or on the tome's when it has no theme: the subject and the header
 * controls on the first row, the rows in two columns under their section headings (icon, name, the value as a second
 * line, a bar), or for a form the settings rows with their switches, back and the leaf arrows in the foot. Every row
 * clicks through to the menu's own button with the menu's own slot; a list longer than a page turns over leaves here
 * first and then over the menu's own pages.
 */
public final class PackPanelPage {
  public static final String LIST = "panel";
  public static final String WIDE = ".wide";
  public static final String BARE = ".bare";
  public static final String FORM = "panel.form";
  /** Paper between the header's text and the first header control. */
  private static final int CONTROL_GAP = 4;
  static final String ROWS = "pref.rows";
  private static final int COLUMNS = 2;

  private PackPanelPage() {
  }

  /** The drawn page and how many leaves the menu takes here. */
  public record Shown(PackPage page, int leaves) {
  }

  /** Whether the pack draws {@code menu} as a panel page rather than the ledger. */
  public static boolean applies(ChestMenu menu) {
    return PanelRows.applies(menu);
  }

  /**
   * Leaf {@code leaf} of {@code menu} for a viewer holding hotbar slot {@code held}; {@code lower} lays it over the
   * player slots too. Clicks reach the menu's buttons with {@code exposed} as their session; {@code turn} shows another
   * leaf.
   */
  public static Shown render(PackResources resources, ChestMenu menu, int leaf, boolean lower, int held, MenuSession exposed,
                             IntConsumer turn) {
    PanelRows rows = PanelRows.of(menu);
    String kit = kit(resources, menu);
    List<String> crumbs = new ArrayList<>();
    for (String crumb : menu.breadcrumb()) {
      crumbs.add(LegacyText.plain(crumb));
    }
    crumbs.add(LegacyText.plain(menu.title()));
    boolean headed = rows.header() != null || !rows.actions().isEmpty();
    String screen = rows.form() ? FORM : LIST + WIDE + (headed ? "" : BARE);
    ScreenLayout layout = resources.layout().screen(screen, lower);
    if (!rows.form() && rows.cells().size() > layout.cards().size()) {
      ScreenLayout columns = resources.layout().screen(LIST + (headed ? "" : BARE), lower);
      if (fitsEveryCard(resources, columns, rows.cells())) {
        screen = LIST + (headed ? "" : BARE);
        layout = columns;
      }
    }
    PageBuilder page = new PageBuilder(resources, layout, new PackResources.PageKit(kit, false), crumbs, false, lower, held);
    List<List<PanelRows.Cell>> leaves;
    if (rows.form()) {
      int perLeaf = Math.max(1, layout.slots(ROWS).size());
      leaves = new ArrayList<>();
      List<PanelRows.Row> all = rows.rows();
      for (int start = 0; start == 0 || start < all.size(); start += perLeaf) {
        List<PanelRows.Cell> chunk = new ArrayList<>();
        for (PanelRows.Row row : all.subList(start, Math.min(all.size(), start + perLeaf))) {
          chunk.add(PanelRows.Cell.of(row));
        }
        leaves.add(chunk);
      }
    } else {
      int columns = screen.contains(WIDE) ? 1 : COLUMNS;
      leaves = PanelRows.leaves(rows.cells(), columns, layout.cards().size() / columns);
    }
    int count = leaves.size();
    int shown = Math.max(0, Math.min(leaf, count - 1));
    if (headed && !rows.form()) {
      header(page, rows, menu, exposed);
    }
    if (rows.form()) {
      form(page, leaves.get(shown), exposed);
    } else if (rows.empty() != null && rows.rows().isEmpty()) {
      list(page, List.of(PanelRows.Cell.of(rows.empty())), exposed);
    } else {
      list(page, leaves.get(shown), exposed);
    }
    foot(page, rows, shown, count, exposed, turn);
    return new Shown(page.build(), count);
  }

  /** The kit of the menu's theme when the pack has its page, else the tome's. */
  static String kit(PackResources resources, ChestMenu menu) {
    if (menu.theme() == null) {
      return PackArt.TOME;
    }
    String kit = PackResources.kit(menu.theme().toString(), 0).kit();
    return resources.manifest().page(kit, PackArt.SINGLE) == null ? PackArt.TOME : kit;
  }

  private static void header(PageBuilder page, PanelRows rows, ChestMenu menu, MenuSession exposed) {
    PanelRows.Row header = rows.header();
    List<PackSlot> seats = page.layout().slots("actions");
    int first = seats.size() - rows.actions().size();
    TextSpec title = beforeControls(page, page.layout().text("title"), seats, first);
    TextSpec summary = beforeControls(page, page.layout().text("summary"), seats, first);
    PackSlot icon = page.layout().slot("icon");
    if (header != null) {
      boolean repeats = LegacyText.plain(header.name()).equals(LegacyText.plain(menu.title()));
      String value = PackLabels.GREY + LegacyText.plain(header.value());
      boolean told;
      if (repeats && !header.value().isEmpty()) {
        told = page.name(title, header.value()).placed();
      } else {
        page.name(title, header.name());
        told = header.value().isEmpty() || page.name(summary, value).placed();
      }
      page.put(icon, PageBuilder.leading(header.button().icon(), told ? List.of() : List.of(value)), bound(header, exposed),
          page.resources().framed(page.kit()));
    } else {
      page.put(icon, PageBuilder.named(menu.title()), null,
          page.resources().sprite(page.kit().replace(":", ":gui/skill/"), page.kit(), false));
      TextSpec two = beforeControls(page, page.layout().text("title.two"), seats, first);
      boolean oneLine = title == null || page.resources().namesWhole(title, LegacyText.plain(menu.title()));
      page.name(oneLine || two == null ? title : two, menu.title());
    }
    for (int index = 0; index < rows.actions().size(); index++) {
      PanelRows.Row action = rows.actions().get(index);
      page.put(seats.get(first + index), action.button().icon(), bound(action, exposed), page.resources().framed(page.kit()));
    }
  }

  /** {@code spec} ending clear of the first header control used, seat {@code first} of {@code seats}. */
  private static TextSpec beforeControls(PageBuilder page, TextSpec spec, List<PackSlot> seats, int first) {
    if (spec == null || first >= seats.size()) {
      return spec;
    }
    int right = page.resources().layout().grid().x(seats.get(first)) - CONTROL_GAP;
    return new TextSpec(spec.x(), spec.y(), Math.max(1, Math.min(spec.width(), right - spec.x())), spec.align(), spec.colour(),
        spec.lines(), spec.pitch(), spec.top(), spec.breaks());
  }

  /**
   * The cells on the page's cards: a heading with its rule, or a row's name with its value under it. A row's tooltip
   * leads with its heading and its value when the title could not draw them.
   */
  static void list(PageBuilder page, List<PanelRows.Cell> cells, MenuSession exposed) {
    List<Card> seats = page.layout().cards();
    List<TextSpec> specs = new ArrayList<>();
    List<String> names = new ArrayList<>();
    List<TextSpec> valueSpecs = new ArrayList<>();
    List<String> values = new ArrayList<>();
    List<Seated> seated = new ArrayList<>();
    String heading = null;
    for (int place = 0; place < cells.size() && place < seats.size(); place++) {
      PanelRows.Cell cell = cells.get(place);
      if (cell == null) {
        continue;
      }
      Card card = seats.get(place);
      if (cell.heading() != null) {
        TextSpec spec = card.text("heading");
        Placement placed = page.name(spec, cell.heading());
        heading = placed.placed() ? null : cell.heading();
        BarSpec rule = card.bar("heading.rule");
        if (rule != null && spec != null) {
          page.rule(rule.from(spec.x() + placed.width() + PackFrame.RULE_GAP));
        }
        continue;
      }
      PanelRows.Row row = cell.row();
      String name = row.name();
      boolean faint = row.role() == TileRole.INFO && row.button().action() == null;
      String inked = faint ? PackLabels.coloured(PackLabels.FAINT, LegacyText.plain(name)) : name;
      TextSpec single = card.text("name.single");
      boolean valued = !row.value().isEmpty() && single != null;
      specs.add(valued ? single : card.text("name"));
      names.add(inked);
      if (valued) {
        valueSpecs.add(card.text("value"));
        values.add(PackLabels.GREY + LegacyText.plain(row.value()));
      }
      if (row.progress() != null) {
        page.bar(card.bar(PackArt.XP), row.progress(), PackLabels.MUTED);
      }
      seated.add(new Seated(card, row, heading, valued ? values.size() - 1 : -1));
    }
    page.names(specs, names);
    List<Placement> placedValues = page.names(valueSpecs, values);
    for (Seated seat : seated) {
      List<String> lead = new ArrayList<>();
      if (seat.heading() != null) {
        lead.add(seat.heading());
      }
      if (seat.value() >= 0 && !placedValues.get(seat.value()).placed()) {
        lead.add(values.get(seat.value()));
      }
      PanelRows.Row row = seat.row();
      page.group(seat.card().cells(), PageBuilder.leading(rowIcon(row), lead), bound(row, exposed), rowLook(page, row));
    }
  }

  /** A row on {@code card} under {@code heading} when the title could not draw it, its value at {@code value} of the page's values or -1. */
  private record Seated(Card card, PanelRows.Row row, String heading, int value) {
  }

  /**
   * Whether every cell fits every card of {@code layout} without a cut: a heading on its one line, a valued row's name and
   * value on one line each, a row without a value on the name's two lines.
   */
  static boolean fitsEveryCard(PackResources resources, ScreenLayout layout, List<PanelRows.Cell> cells) {
    for (Card card : layout.cards()) {
      for (PanelRows.Cell cell : cells) {
        PanelRows.Row row = cell.row();
        boolean fits = cell.heading() != null ? oneLine(resources, card.text("heading"), cell.heading())
            : row.value().isEmpty() ? fits(resources, card.text("name"), row.name())
            : oneLine(resources, card.text("name.single"), row.name()) && oneLine(resources, card.text("value"), row.value());
        if (!fits) {
          return false;
        }
      }
    }
    return true;
  }

  private static boolean fits(PackResources resources, TextSpec spec, String text) {
    return spec != null && (resources.fitsDefaultFont(spec, LegacyText.plain(text)) || oneLine(resources, spec, text));
  }

  /** Whether {@code name} fits on {@code spec}'s one line in the default font or, when the pack has it, the condensed one. */
  static boolean oneLine(PackResources resources, TextSpec spec, String name) {
    String plain = LegacyText.plain(name);
    if (spec == null) {
      return false;
    }
    if (resources.fitsDefaultFont(spec, plain)) {
      return true;
    }
    PackManifest.Condensed condensed = resources.manifest().condensed();
    return condensed != null && condensed.metrics().covers(plain) && condensed.metrics().fits(plain, spec.width());
  }

  /**
   * Each row's label left of its control, its value under the label when the label fits one line; otherwise the label
   * takes two lines and the value, like one the title could not draw, leads the control's tooltip.
   */
  private static void form(PageBuilder page, List<PanelRows.Cell> cells, MenuSession exposed) {
    List<PackSlot> controls = page.layout().slots(ROWS);
    for (int index = 0; index < cells.size() && index < controls.size(); index++) {
      PanelRows.Row row = cells.get(index).row();
      PackSlot control = controls.get(index);
      int x = page.resources().layout().grid().x(control);
      int y = page.resources().layout().grid().y(control);
      String value = value(row);
      TextSpec labelSpec = page.layout().text("pref.label");
      boolean valued = !value.isEmpty() && labelSpec != null
          && page.resources().namesWhole(labelSpec.moved(x, y), LegacyText.plain(row.name()));
      page.name(page.layout().text(valued ? "pref.label" : "pref.label.single").moved(x, y), row.name());
      boolean told = value.isEmpty() || (valued && page.name(page.layout().text("pref.value").moved(x, y), value).placed());
      if (index < cells.size() - 1) {
        BarSpec rule = page.layout().bar("pref.rule");
        page.rule(rule == null ? null : rule.moved(x, y));
      }
      page.put(control, PageBuilder.leading(described(row), told ? List.of() : List.of(PackLabels.GREY + LegacyText.plain(value))),
          bound(row, exposed), controlLook(page, row));
    }
  }

  /** What a form row shows under its label: its hint's current value, else its meta value. */
  static String value(PanelRows.Row row) {
    MenuHint hint = row.button().hint();
    if (hint != null && hint.kind() != MenuHint.Kind.TOGGLE && hint.kind() != MenuHint.Kind.NAVIGATION
        && hint.kind() != MenuHint.Kind.DESTRUCTIVE && !hint.value().isEmpty()) {
      return hint.value();
    }
    return row.value();
  }

  private static SlotLook controlLook(PageBuilder page, PanelRows.Row row) {
    MenuHint hint = row.button().hint();
    String key = control(hint);
    return key == null ? page.resources().framed(page.kit()) : page.resources().item(key, page.kit());
  }

  /** The pack control a hinted row shows, or null for the row's own icon. */
  static String control(MenuHint hint) {
    if (hint == null) {
      return null;
    }
    return switch (hint.kind()) {
      case TOGGLE -> "ON".equals(hint.value()) ? PackArt.CHECK_ON : PackArt.CHECK;
      case CHOICE, NAVIGATION -> PackArt.NEXT;
      case NUMBER, TEXT -> PackArt.MORE;
      default -> null;
    };
  }

  private static MenuIcon rowIcon(PanelRows.Row row) {
    return control(row.button().hint()) != null ? described(row) : row.button().icon();
  }

  private static SlotLook rowLook(PageBuilder page, PanelRows.Row row) {
    return control(row.button().hint()) != null ? controlLook(page, row) : page.resources().framed(page.kit());
  }

  /** The row's name and lore on a plain icon, for slots whose face the pack draws. */
  private static MenuIcon described(PanelRows.Row row) {
    return PageBuilder.named(row.name(), row.lore()).withAmount(row.button().icon().amount());
  }

  private static void foot(PageBuilder page, PanelRows rows, int leaf, int count, MenuSession exposed, IntConsumer turn) {
    PanelRows.Row back = rows.chrome().get("back");
    if (back != null && back.button().action() != null) {
      page.control(page.layout().slot("foot.back"), PageBuilder.named(AdaptLanguage.text(GuiMessages.BACK)), bound(back, exposed),
          PackArt.BACK);
    }
    MenuAction previous = leaf > 0 ? (MenuClick click) -> turn.accept(leaf - 1) : bound(menuPage(rows, "previous"), exposed);
    MenuAction next = leaf < count - 1 ? (MenuClick click) -> turn.accept(leaf + 1) : bound(menuPage(rows, "next"), exposed);
    if (previous == null && next == null) {
      return;
    }
    page.control(page.layout().slot("foot.previous"), PageBuilder.named(AdaptLanguage.text(GuiMessages.PREVIOUS)), previous,
        previous != null ? PackArt.PREVIOUS : PackArt.PREVIOUS_OFF);
    page.control(page.layout().slot("foot.next"), PageBuilder.named(AdaptLanguage.text(GuiMessages.NEXT)), next,
        next != null ? PackArt.NEXT : PackArt.NEXT_OFF);
    if (count > 1) {
      page.text("foot.count", (leaf + 1) + PageBuilder.SEPARATOR + count);
    }
  }

  /** The menu's own page button toward {@code direction}, or null when it has none that clicks. */
  private static PanelRows.Row menuPage(PanelRows rows, String direction) {
    PanelRows.Row row = rows.chrome().get(direction);
    return row == null || row.button().action() == null ? null : row;
  }

  /** The row's own click with the session callers hold and the row's own slot, or null when it does nothing. */
  static MenuAction bound(PanelRows.Row row, MenuSession exposed) {
    if (row == null || row.button().action() == null) {
      return null;
    }
    MenuAction action = row.button().action();
    int slot = row.slot();
    return (MenuClick click) -> action.click(new MenuClick(click.viewer(), exposed, slot, click.kind()));
  }
}

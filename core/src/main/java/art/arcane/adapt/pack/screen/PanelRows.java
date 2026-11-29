package art.arcane.adapt.pack.screen;

import art.arcane.adapt.client.protocol.TileRole;
import art.arcane.adapt.client.server.panel.PanelViews;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuIcon;
import art.arcane.adapt.platform.menu.MenuLayout;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A list or form menu read for a pack panel page: its subject (the header button), its header controls, its rows in
 * slot order with their section headings, a lone fact shown as the empty state, and the slots of its foot controls
 * (back, previous, next). Roles come from the same inference the native panel uses.
 */
record PanelRows(Row header, List<Row> actions, List<Row> rows, Row empty, Map<String, Row> chrome, boolean form) {
  /** The most header controls a page shows; further actions become rows. */
  static final int MAX_ACTIONS = 3;
  private static final Set<String> FOOT = Set.of("back", "previous", "next", "first", "last");

  PanelRows {
    actions = List.copyOf(actions);
    rows = List.copyOf(rows);
    chrome = Map.copyOf(chrome);
  }

  /** One button of the menu, with its slot, its role and the section it sits under (empty for none). */
  record Row(int slot, MenuButton button, TileRole role, String section) {
    Row {
      Objects.requireNonNull(button, "button");
      Objects.requireNonNull(role, "role");
      Objects.requireNonNull(section, "section");
    }

    String name() {
      return PanelRows.name(button);
    }

    List<String> lore() {
      return PanelRows.lore(button);
    }

    String value() {
      return button.meta().value();
    }

    Double progress() {
      return button.meta().progress();
    }
  }

  /** One place of a leaf: a section heading or a row. */
  record Cell(String heading, Row row) {
    static Cell heading(String text) {
      return new Cell(text, null);
    }

    static Cell of(Row row) {
      return new Cell(null, row);
    }
  }

  /**
   * Whether {@code menu} is drawn as a pack panel page: it declares itself a list or a form, or has a theme and no
   * layout. Menus that take items from the player's inventory keep the ledger, which leaves those slots real.
   */
  static boolean applies(ChestMenu menu) {
    if (menu.freePlayerInventory()) {
      return false;
    }
    return menu.layout() == null ? menu.theme() != null : menu.layout() != MenuLayout.GRID;
  }

  static PanelRows of(ChestMenu menu) {
    Row header = null;
    List<Row> actions = new ArrayList<>();
    List<Row> rows = new ArrayList<>();
    List<Row> facts = new ArrayList<>();
    Map<String, Row> chrome = new LinkedHashMap<>();
    boolean form = menu.layout() == MenuLayout.FORM;
    for (Map.Entry<Integer, MenuButton> entry : menu.buttons().entrySet()) {
      MenuButton button = entry.getValue();
      TileRole role = role(button);
      Row row = new Row(entry.getKey(), button, role, button.meta().section());
      String target = chrome(button);
      if (role == TileRole.DECORATION || "page-info".equals(target)) {
        continue;
      }
      if (target != null) {
        chrome.putIfAbsent(target, row);
        continue;
      }
      if (role == TileRole.HEADER && header == null) {
        header = row;
      } else if (role == TileRole.ACTION && actions.size() < MAX_ACTIONS && !form) {
        actions.add(row);
      } else if (role == TileRole.INFO || role == TileRole.HEADER) {
        facts.add(row);
        rows.add(row);
      } else {
        rows.add(row);
      }
    }
    Row empty = null;
    if (rows.size() == 1 && facts.size() == 1) {
      empty = facts.get(0);
      rows.clear();
    }
    form |= menu.layout() == null && rows.stream().anyMatch((Row row) -> row.role() == TileRole.SETTING);
    return new PanelRows(header, actions, rows, empty, chrome, form);
  }

  /** The rows with a heading before each change of section, in order. */
  List<Cell> cells() {
    List<Cell> cells = new ArrayList<>();
    String section = "";
    for (Row row : rows) {
      if (!row.section().isEmpty() && !row.section().equals(section)) {
        cells.add(Cell.heading(row.section()));
      }
      section = row.section();
      cells.add(Cell.of(row));
    }
    return cells;
  }

  /**
   * {@code cells} laid into leaves of {@code columns} columns of {@code lines} places, each column filled top to bottom
   * (an empty place is null): a heading never takes a column's last place (it moves on with the row after it), and a
   * leaf that starts inside a section repeats its heading. A list that fits one leaf is shared evenly between the
   * columns.
   */
  static List<List<Cell>> leaves(List<Cell> cells, int columns, int lines) {
    if (columns > 1 && cells.size() <= columns * lines) {
      int even = (cells.size() + columns - 1) / columns;
      for (int depth = even; depth < lines; depth++) {
        List<List<Cell>> shallow = flow(cells, columns, depth);
        if (shallow.size() == 1) {
          return List.of(spread(shallow.get(0), depth, lines));
        }
      }
    }
    return flow(cells, columns, lines);
  }

  /** {@code leaf}, laid {@code depth} places to a column, on columns of {@code lines} places. */
  private static List<Cell> spread(List<Cell> leaf, int depth, int lines) {
    List<Cell> placed = new ArrayList<>();
    for (int index = 0; index < leaf.size(); index++) {
      int at = (index / depth) * lines + (index % depth);
      while (placed.size() < at) {
        placed.add(null);
      }
      placed.add(leaf.get(index));
    }
    return placed;
  }

  private static List<List<Cell>> flow(List<Cell> cells, int columns, int lines) {
    int places = columns * lines;
    List<List<Cell>> leaves = new ArrayList<>();
    List<Cell> leaf = new ArrayList<>();
    String section = null;
    for (Cell cell : cells) {
      boolean heading = cell.heading() != null;
      if (heading) {
        section = cell.heading();
        if (lines > 1 && leaf.size() % lines == lines - 1) {
          leaf.add(null);
        }
      }
      if (leaf.size() >= places) {
        leaves.add(leaf);
        leaf = new ArrayList<>();
        if (!heading && section != null && !cell.row().section().isEmpty() && lines > 1) {
          leaf.add(Cell.heading(section));
        }
      }
      leaf.add(cell);
    }
    if (!leaf.isEmpty() || leaves.isEmpty()) {
      leaves.add(leaf);
    }
    return leaves;
  }

  static TileRole role(MenuButton button) {
    List<String> lore = lore(button);
    return PanelViews.role(button, name(button), lore);
  }

  /** The foot target a navigation button stands for, {@code page-info} included, or null. */
  static String chrome(MenuButton button) {
    MenuHint hint = button.hint();
    if (hint == null || hint.kind() != MenuHint.Kind.NAVIGATION) {
      return null;
    }
    String target = hint.value().toLowerCase(Locale.ROOT);
    return FOOT.contains(target) || "page-info".equals(target) ? target : null;
  }

  static String name(MenuButton button) {
    if (button.meta().label() != null) {
      return button.meta().label();
    }
    MenuIcon icon = button.icon();
    String name = icon.name() != null ? icon.name() : icon.item() == null ? null : icon.item().displayName();
    return name == null ? "" : name;
  }

  static List<String> lore(MenuButton button) {
    MenuIcon icon = button.icon();
    return !icon.lore().isEmpty() || icon.item() == null ? icon.lore() : icon.item().lore();
  }
}

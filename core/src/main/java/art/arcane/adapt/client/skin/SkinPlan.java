package art.arcane.adapt.client.skin;

import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.theme.ToneRule;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuSkin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * What a skinned chest, dispenser, hopper or station window looks like, as draw steps in container pixels (0,0 is the vanilla container's
 * top-left, so chest slot items sit at {@code 8 + 18 * column, 18 + 18 * row}; see {@link Window}). The client mod draws these steps over its container screen;
 * the resource pack bakes the same pieces at the same positions as title glyphs. Pieces name art in
 * {@code assets/adapt/textures/gui/skin/<kit>/} (and its {@code dark/} copy), ghosts in {@code skin/ghost/}.
 */
public final class SkinPlan {
  public static final String PAGE = "page";
  public static final String PANEL = "panel";
  public static final String WELL = "well";
  public static final String STORE = "store";
  public static final String BUTTON = "button";
  public static final String RIM = "rim";
  public static final String GHOST = "ghost/";
  /** Kit art used when a skin names a kit without its own. */
  public static final String FALLBACK_KIT = "golemancy";
  /** Pixels a panel reaches past its cells; keep a free cell, or the chest edge, around a panel. */
  public static final int PANEL_REACH = 2;
  /** Page margin around the container. */
  public static final int PAGE_MARGIN = 4;
  /** Height of the kit header over a station window, which ends at the window's top edge. */
  public static final int HEADER_HEIGHT = 20;
  /** Slots of a hopper window. */
  public static final int HOPPER_SLOTS = 5;
  public static final int CELL = 18;
  public static final int CHEST_X = 8;
  public static final int CHEST_Y = 18;
  public static final int TITLE_Y = 6;
  public static final int TEXT_HEIGHT = 8;
  /** Distance between the tops of a wrapped label's lines. */
  public static final int LINE_PITCH = 9;
  /** Ghost outlines are drawn in ink at this alpha. */
  public static final int GHOST_ALPHA = 0x70;

  private SkinPlan() {
  }

  /** A sprite: {@code piece} drawn at its size, or nine-sliced to {@code width} by {@code height} for page and panel. */
  public record Sprite(String piece, int x, int y, int width, int height, int tint) {
    public Sprite {
      Objects.requireNonNull(piece, "piece");
    }
  }

  /**
   * Plain text inside {@code width}: wrapped at spaces over at most {@code lines} lines {@link #LINE_PITCH} apart, the
   * last cut short when the text runs past it.
   */
  public record Text(String text, int x, int y, int width, int lines, MenuSkin.Align align, int colour, boolean heading) {
    public Text {
      Objects.requireNonNull(text, "text");
      Objects.requireNonNull(align, "align");
    }
  }

  /**
   * Everything drawn under the items, then the text. {@code hidden} lists chest slots whose icon is not drawn: background
   * filler, and sockets whose ghost replaces it (their tooltip stays).
   */
  public record Steps(int width, int height, List<Sprite> sprites, List<Text> texts, List<Integer> hidden) {
    public Steps {
      sprites = List.copyOf(sprites);
      texts = List.copyOf(texts);
      hidden = List.copyOf(hidden);
    }
  }

  /**
   * The vanilla window a skin is drawn over, in container pixels: a generic chest of 1 to 6 rows, the 3 by 3 dispenser
   * (a 9-slot storage window opens as one), the hopper's row of 5, or a {@link HostMenus.Shape#STATION} window with its own
   * art and no grid (a furnace, brewing stand, crafting table, anvil and the like), which keeps that art under a kit
   * header above it. A grid's slots run left to right, top to bottom over {@code columns} by {@code rows} cells whose
   * first item sits at ({@code slotX}, {@code slotY}); the player's inventory starts at {@code inventoryY}. A dispenser
   * centres its title, the others start it at the left.
   */
  public record Window(HostMenus.Shape shape, int columns, int rows, int slotX, int slotY, int height, int inventoryY,
                       boolean centredTitle) {
    public static final Window DISPENSER = new Window(HostMenus.Shape.DISPENSER, MenuSkin.DISPENSER_SIDE, MenuSkin.DISPENSER_SIDE,
        62, 17, 166, 84, true);
    public static final Window HOPPER = new Window(HostMenus.Shape.HOPPER, HOPPER_SLOTS, 1, 44, 20, 133, 51, false);
    public static final Window STATION = new Window(HostMenus.Shape.STATION, 0, 0, CHEST_X, CHEST_Y, 166, 84, false);

    public Window {
      Objects.requireNonNull(shape, "shape");
      boolean grid = columns >= 1 && columns <= ChestMenu.COLUMNS && rows >= 1 && rows <= ChestMenu.MAX_ROWS;
      if (shape == HostMenus.Shape.STATION ? columns != 0 || rows != 0 : !grid) {
        throw new IllegalArgumentException(shape + " window of " + columns + "x" + rows);
      }
    }

    /** The generic chest window of {@code rows}. */
    public static Window chest(int rows) {
      return new Window(HostMenus.Shape.CHEST, ChestMenu.COLUMNS, rows, CHEST_X, CHEST_Y, containerHeight(rows),
          SkinPlan.inventoryY(rows), false);
    }

    /** The window of a container that opens as {@code window}. */
    public static Window of(HostMenus.ContainerWindow window) {
      return switch (window.shape()) {
        case CHEST -> chest(window.rows());
        case DISPENSER -> DISPENSER;
        case HOPPER -> HOPPER;
        case STATION -> STATION;
      };
    }

    /**
     * The window a storage window of {@code size} slots opens as: a chest for 2 to 6 whole rows, the dispenser for 9
     * slots, null for anything else.
     */
    public static Window storage(int size) {
      if (size == DISPENSER.size()) {
        return DISPENSER;
      }
      return size >= 2 * ChestMenu.COLUMNS && size <= ChestMenu.MAX_ROWS * ChestMenu.COLUMNS && size % ChestMenu.COLUMNS == 0
          ? chest(size / ChestMenu.COLUMNS) : null;
    }

    /**
     * The skin {@code kit} dresses this window with when it holds real items: every slot a {@link MenuSkin.Role#STORE}
     * well inside one panel, or for a station window no cells at all, only its header.
     */
    public MenuSkin skin(String id, String kit) {
      return switch (shape) {
        case CHEST -> MenuSkin.storage(id, kit, rows);
        case DISPENSER -> MenuSkin.dispenserStorage(id, kit);
        case HOPPER -> {
          MenuSkin.Builder builder = MenuSkin.builder(id, kit).panel(0, 0, columns, rows, "");
          for (int slot = 0; slot < size(); slot++) {
            builder.cell(slot, MenuSkin.Cell.of(MenuSkin.Role.STORE));
          }
          yield builder.build();
        }
        case STATION -> MenuSkin.builder(id, kit).build();
      };
    }

    public int size() {
      return columns * rows;
    }

    /** The window slot of a cell. */
    public int slot(int row, int column) {
      return (row * columns) + column;
    }

    /** Left edge of a column's well. */
    public int cellX(int column) {
      return slotX - 1 + (column * CELL);
    }

    /** Top edge of a row's well. */
    public int cellY(int row) {
      return slotY - 1 + (row * CELL);
    }

    /** Text top for a line centred in {@code row}. */
    public int textY(int row) {
      return slotY + (row * CELL) + ((CELL - TEXT_HEIGHT) / 2) - 1;
    }

    /** Top of the hotbar under the inventory. */
    public int hotbarY() {
      return inventoryY + (3 * CELL) + 4;
    }

    /**
     * This window as {@code skin} draws it: a chest without its trailing rows of {@link MenuSkin.Role#ABSENT} cells,
     * keeping at least one row. A dispenser keeps its grid.
     */
    public Window shown(MenuSkin skin) {
      if (shape != HostMenus.Shape.CHEST) {
        return this;
      }
      int kept = rows;
      while (kept > 1 && absentRow(skin, kept - 1)) {
        kept--;
      }
      return kept == rows ? this : chest(kept);
    }

    private boolean absentRow(MenuSkin skin, int row) {
      for (int column = 0; column < columns; column++) {
        MenuSkin.Cell cell = skin.cells().get(slot(row, column));
        if (cell == null || cell.role() != MenuSkin.Role.ABSENT) {
          return false;
        }
      }
      return true;
    }

    /** Whether every panel, label and field of {@code skin} lies inside this window's grid. */
    public boolean fits(MenuSkin skin) {
      for (MenuSkin.Panel panel : skin.panels()) {
        if (panel.column() + panel.width() > columns || panel.row() + panel.height() > rows) {
          return false;
        }
      }
      for (MenuSkin.Label label : skin.labels()) {
        if (label.column() + label.width() > columns || label.row() >= rows) {
          return false;
        }
      }
      for (MenuSkin.Field field : skin.fields()) {
        if (field.column() + field.width() > columns || field.row() >= rows) {
          return false;
        }
      }
      return true;
    }
  }

  /** The vanilla container height for a chest of {@code rows}. */
  public static int containerHeight(int rows) {
    return 114 + (rows * CELL);
  }

  /** Top of the player's inventory rows under a chest of {@code rows}. */
  public static int inventoryY(int rows) {
    return CHEST_Y + (rows * CELL) + 13;
  }

  /** Top of the hotbar under a chest of {@code rows}. */
  public static int hotbarY(int rows) {
    return inventoryY(rows) + (3 * CELL) + 4;
  }

  /** The steps for {@code skin} over a chest of {@code rows}; see {@link #plan(MenuSkin, Window, String, Map, PageTone)}. */
  public static Steps plan(MenuSkin skin, int rows, String title, Map<Integer, MenuSkin.Cell> cells, PageTone tone) {
    return plan(skin, Window.chest(rows), title, cells, tone);
  }

  /**
   * The steps for {@code skin} over {@code window}, titled {@code title}, with {@code cells} as resolved for every slot
   * (see {@link MenuSkin#cell}). Panels and labels off the window's grid are left out. Colours are for {@code tone}.
   */
  public static Steps plan(MenuSkin skin, Window window, String title, Map<Integer, MenuSkin.Cell> cells, PageTone tone) {
    if (window.shape() == HostMenus.Shape.STATION) {
      return header(window, title, tone);
    }
    int width = 176;
    int height = window.height();
    int rows = window.rows();
    List<Sprite> sprites = new ArrayList<>();
    List<Text> texts = new ArrayList<>();
    List<Integer> hidden = new ArrayList<>();
    sprites.add(new Sprite(PAGE, -PAGE_MARGIN, -PAGE_MARGIN, width + (2 * PAGE_MARGIN), height + (2 * PAGE_MARGIN), -1));
    for (MenuSkin.Panel panel : skin.panels()) {
      if (panel.row() + panel.height() > rows || panel.column() + panel.width() > window.columns()) {
        continue;
      }
      int x = window.cellX(panel.column()) - PANEL_REACH;
      int y = window.cellY(panel.row()) - PANEL_REACH;
      sprites.add(new Sprite(PANEL, x, y, (panel.width() * CELL) + (2 * PANEL_REACH),
          (panel.height() * CELL) + (2 * PANEL_REACH), tint(panel.tone(), tone)));
      if (!panel.heading().isEmpty()) {
        int headingY = panel.row() == 0 ? TITLE_Y : window.textY(panel.row() - 1);
        texts.add(new Text(panel.heading(), window.cellX(panel.column()) + 1, headingY, (panel.width() * CELL) - 2, 1,
            MenuSkin.Align.LEFT, ink(Ink.HEADING, tone), true));
      }
    }
    for (int slot = 0; slot < window.size(); slot++) {
      MenuSkin.Cell cell = cells.get(slot);
      if (cell == null) {
        continue;
      }
      int x = window.cellX(slot % window.columns());
      int y = window.cellY(slot / window.columns());
      String piece = switch (cell.role()) {
        case SOCKET -> WELL;
        case STORE -> STORE;
        case BUTTON -> BUTTON;
        default -> null;
      };
      if (piece != null) {
        sprites.add(new Sprite(piece, x, y, CELL, CELL, -1));
      }
      if (cell.tone() != MenuSkin.Tone.PLAIN && !background(cell)) {
        sprites.add(new Sprite(RIM, x, y, CELL, CELL, tint(cell.tone(), tone)));
      }
      if (background(cell)) {
        hidden.add(slot);
        continue;
      }
      if (!cell.ghost().isEmpty()) {
        sprites.add(new Sprite(GHOST + cell.ghost(), x + 1, y + 1, 16, 16,
            (GHOST_ALPHA << 24) | (ink(Ink.TEXT, tone) & 0xFFFFFF)));
        hidden.add(slot);
      }
    }
    for (int line = 0; line < 3; line++) {
      for (int column = 0; column < ChestMenu.COLUMNS; column++) {
        sprites.add(new Sprite(STORE, cellX(column), window.inventoryY() - 1 + (line * CELL), CELL, CELL, -1));
      }
    }
    for (int column = 0; column < ChestMenu.COLUMNS; column++) {
      sprites.add(new Sprite(STORE, cellX(column), window.hotbarY() - 1, CELL, CELL, -1));
    }
    for (MenuSkin.Label label : skin.labels()) {
      if (label.row() >= rows || label.column() + label.width() > window.columns()) {
        continue;
      }
      texts.add(new Text(label.text(), window.cellX(label.column()) + 1, window.textY(label.row()), (label.width() * CELL) - 2,
          lines(skin, label, window, cells), label.align(),
          label.tone() == MenuSkin.Tone.PLAIN ? ink(Ink.TEXT, tone) : tint(label.tone(), tone), false));
    }
    if (!skin.note().isEmpty()) {
      texts.addFirst(new Text(skin.note(), CHEST_X, TITLE_Y, width - (2 * CHEST_X), 1, MenuSkin.Align.RIGHT,
          ink(Ink.TEXT, tone), false));
    }
    String plainTitle = plain(title);
    if (!plainTitle.isEmpty()) {
      texts.addFirst(new Text(plainTitle, CHEST_X, TITLE_Y, width - (2 * CHEST_X), 1,
          window.centredTitle() ? MenuSkin.Align.CENTER : MenuSkin.Align.LEFT, ink(Ink.TITLE, tone), true));
    }
    return new Steps(width, height, sprites, texts, hidden);
  }

  /**
   * A station window's steps: the kit's header panel above the window, from page margin to page margin, and the title
   * on the window's own title line. The window's art, slots and every other pixel stay vanilla.
   */
  private static Steps header(Window window, String title, PageTone tone) {
    int width = 176;
    List<Text> texts = new ArrayList<>();
    String plainTitle = plain(title);
    if (!plainTitle.isEmpty()) {
      texts.add(new Text(plainTitle, CHEST_X, TITLE_Y, width - (2 * CHEST_X), 1, MenuSkin.Align.LEFT, ink(Ink.TITLE, tone), true));
    }
    Sprite plate = new Sprite(PANEL, -PAGE_MARGIN, -HEADER_HEIGHT, width + (2 * PAGE_MARGIN), HEADER_HEIGHT, -1);
    return new Steps(width, window.height(), List.of(plate), texts, List.of());
  }

  /**
   * How many lines {@code label} may take: one in its own row and two more in each row below it whose cells under the
   * label are free (no well, button or shown item) and hold no other label, panel or panel heading.
   */
  static int lines(MenuSkin skin, MenuSkin.Label label, Window window, Map<Integer, MenuSkin.Cell> cells) {
    int free = 0;
    for (int row = label.row() + 1; row < window.rows() && rowFree(skin, label, window, row, cells); row++) {
      free++;
    }
    return 1 + (2 * free);
  }

  private static boolean rowFree(MenuSkin skin, MenuSkin.Label label, Window window, int row, Map<Integer, MenuSkin.Cell> cells) {
    int from = label.column();
    int to = label.column() + label.width();
    for (int column = from; column < to; column++) {
      MenuSkin.Cell cell = cells.get(window.slot(row, column));
      if (cell != null && !background(cell)) {
        return false;
      }
    }
    for (MenuSkin.Label other : skin.labels()) {
      if (other != label && other.row() == row && other.column() < to && other.column() + other.width() > from) {
        return false;
      }
    }
    for (MenuSkin.Panel panel : skin.panels()) {
      boolean across = panel.column() < to && panel.column() + panel.width() > from;
      boolean covers = row >= panel.row() && row < panel.row() + panel.height();
      boolean heading = !panel.heading().isEmpty() && row == panel.row() - 1;
      if (across && (covers || heading)) {
        return false;
      }
    }
    return true;
  }

  /** Whether {@code cell} is drawn as page: background, or a slot that is not part of the window. */
  public static boolean background(MenuSkin.Cell cell) {
    return cell.role() == MenuSkin.Role.NONE || cell.role() == MenuSkin.Role.ABSENT;
  }

  /** {@code text} without section-sign colour codes: a chest title tinted for plain chests reads in the kit's ink here. */
  static String plain(String text) {
    StringBuilder out = new StringBuilder(text.length());
    for (int index = 0; index < text.length(); index++) {
      char current = text.charAt(index);
      if (current == '\u00A7' && index + 1 < text.length()) {
        index++;
      } else {
        out.append(current);
      }
    }
    return out.toString();
  }

  /** The cells of {@code menu}'s skin, declared or implied, for every slot. */
  public static Map<Integer, MenuSkin.Cell> cells(ChestMenu menu) {
    MenuSkin skin = Objects.requireNonNull(menu.skin(), "skin");
    TreeMap<Integer, MenuSkin.Cell> cells = new TreeMap<>();
    for (int slot = 0; slot < menu.size(); slot++) {
      MenuSkin.Cell cell = skin.cell(slot, menu.button(slot));
      if (cell != null) {
        cells.put(slot, cell);
      }
    }
    return cells;
  }

  /** {@code menu}'s skin with every slot's cell spelled out, as clients without the menu's buttons need it. */
  public static MenuSkin resolved(ChestMenu menu) {
    MenuSkin skin = Objects.requireNonNull(menu.skin(), "skin");
    MenuSkin.Builder builder = MenuSkin.builder(skin.id(), skin.kit());
    for (MenuSkin.Panel panel : skin.panels()) {
      builder.panel(panel);
    }
    for (MenuSkin.Label label : skin.labels()) {
      builder.label(label.column(), label.row(), label.width(), label.text(), label.tone(), label.align());
    }
    for (Map.Entry<Integer, MenuSkin.Cell> cell : cells(menu).entrySet()) {
      builder.cell(cell.getKey(), cell.getValue());
    }
    for (MenuSkin.Field field : skin.fields()) {
      builder.field(field.column(), field.row(), field.width());
    }
    for (Map.Entry<String, String> entry : skin.data().entrySet()) {
      builder.data(entry.getKey(), entry.getValue());
    }
    return builder.build();
  }

  /** Left edge of a chest cell's well. */
  public static int cellX(int column) {
    return CHEST_X - 1 + (column * CELL);
  }

  /** Text top for a line centred in chest {@code row}. */
  public static int textY(int row) {
    return CHEST_Y + (row * CELL) + ((CELL - TEXT_HEIGHT) / 2) - 1;
  }

  public enum Ink {
    TITLE,
    HEADING,
    TEXT
  }

  /** Ink colours on the kit's paper, light book values mirrored for dark paper. */
  public static int ink(Ink ink, PageTone tone) {
    int light = switch (ink) {
      case TITLE -> 0xFF1F3A1F;
      case HEADING -> 0xFF2E5A2E;
      case TEXT -> 0xFF2A332A;
    };
    return ToneRule.toned(light, tone);
  }

  /** A tone's colour as ink and as a rim. */
  public static int tint(MenuSkin.Tone state, PageTone tone) {
    int light = switch (state) {
      case ACTIVE -> 0xFF2F6B2F;
      case IDLE -> 0xFF5A5A52;
      case WARNING -> 0xFF8A5200;
      case BROKEN -> 0xFFA3261F;
      default -> 0xFFFFFFFF;
    };
    return light == 0xFFFFFFFF ? -1 : ToneRule.toned(light, tone);
  }

  /** The paper colours text is written on, for contrast checks: page and panel. */
  public static List<Integer> papers(PageTone tone) {
    return List.of(ToneRule.toned(0xFFE6EEDD, tone), ToneRule.toned(0xFFD3DFC8, tone));
  }
}

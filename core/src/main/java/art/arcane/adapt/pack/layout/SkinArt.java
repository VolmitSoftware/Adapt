package art.arcane.adapt.pack.layout;

import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.client.skin.SkinPlan;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuSkin;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;

/**
 * The paint keys of skinned chest pages: every piece {@link SkinPlan} can ask for, baked as a title glyph at each container
 * y it can occur at. The bake makes {@link #pieces}; the renderer asks for the same keys, so the two read one list. A
 * piece's x is free (its glyph's left edge is the sprite's x), its y is in the key.
 * <ul>
 *   <li>The page, nine-sliced, once per grid window: each chest row count, the dispenser and the hopper.</li>
 *   <li>The header over a station window, as the three parts of a panel.</li>
 *   <li>A panel as a left cap, an 18-pixel middle strip repeated once per cell past the first, and a right cap, for every
 *   start row and height in rows of every window.</li>
 *   <li>Well, store and button at every cell row of every window; the store also at every inventory and hotbar row.</li>
 *   <li>The rim pre-tinted for each tone but plain, and every ghost pre-tinted in the ghost ink, at every cell row.</li>
 * </ul>
 */
public final class SkinArt {
  /** Nine-slice borders of the shipped {@code page.json} and {@code panel.json}. */
  public static final int PAGE_BORDER = 10;
  public static final int PANEL_BORDER = 4;
  /** A panel's ends: half of a one-cell panel, so any width is two caps and whole cells of middle between them. */
  public static final int PANEL_CAP = (SkinPlan.CELL + (2 * SkinPlan.PANEL_REACH)) / 2;
  public static final List<MenuSkin.Tone> RIM_TONES = List.of(MenuSkin.Tone.ACTIVE, MenuSkin.Tone.IDLE, MenuSkin.Tone.WARNING,
      MenuSkin.Tone.BROKEN);
  public static final String LEFT = "left";
  public static final String MIDDLE = "middle";
  public static final String RIGHT = "right";
  private static final String PREFIX = "skin/";

  private SkinArt() {
  }

  /**
   * One glyph to bake: its key, the plan piece it draws ({@code page}, {@code panel}, {@code well} ... or
   * {@code ghost/<name>}), the panel part or null, its container y, its size, and the tone its rim is tinted for or null.
   */
  public record Piece(String key, String piece, String part, int y, int width, int height, MenuSkin.Tone tone) {
    public Piece {
      Objects.requireNonNull(key, "key");
      Objects.requireNonNull(piece, "piece");
    }
  }

  /** The art folder of {@code kit}: a skin's kit id without its namespace. */
  public static String folder(String kit) {
    return kit.substring(kit.indexOf(':') + 1);
  }

  public static String page(String kit, int rows) {
    return page(kit, SkinPlan.Window.chest(rows));
  }

  /**
   * The key whose glyph shows {@code kit} is baked for {@code window}: its page, or for a station window the header's left
   * cap.
   */
  public static String probe(String kit, SkinPlan.Window window) {
    return window.shape() == HostMenus.Shape.STATION ? panel(kit, LEFT, -SkinPlan.HEADER_HEIGHT, SkinPlan.HEADER_HEIGHT)
        : page(kit, window);
  }

  /** The page of {@code window}: {@code page_r<rows>} for a chest, {@code page_<columns>x<rows>} for the dispenser and hopper. */
  public static String page(String kit, SkinPlan.Window window) {
    String shape = window.columns() == ChestMenu.COLUMNS ? "r" + window.rows() : window.columns() + "x" + window.rows();
    return PREFIX + kit + "/page_" + shape;
  }

  /** One part of a panel whose top is {@code y} and which is {@code height} pixels tall. */
  public static String panel(String kit, String part, int y, int height) {
    return PREFIX + kit + "/panel_" + part + "@" + y + "x" + height;
  }

  /** A well, store or button whose top is {@code y}. */
  public static String cell(String kit, String piece, int y) {
    return PREFIX + kit + "/" + piece + "@" + y;
  }

  public static String rim(String kit, MenuSkin.Tone tone, int y) {
    return PREFIX + kit + "/rim_" + tone.name().toLowerCase(Locale.ROOT) + "@" + y;
  }

  public static String ghost(String name, int y) {
    return PREFIX + "ghost/" + name + "@" + y;
  }

  /** Every piece of {@code kit} and every ghost of {@code ghosts}, for every chest row count and the dispenser. */
  public static List<Piece> pieces(String kit, List<String> ghosts) {
    Map<String, Piece> pieces = new LinkedHashMap<>();
    TreeSet<Integer> cellRows = new TreeSet<>();
    TreeSet<Integer> storeRows = new TreeSet<>();
    for (SkinPlan.Window window : windows()) {
      if (window.shape() == HostMenus.Shape.STATION) {
        panel(pieces, kit, -SkinPlan.HEADER_HEIGHT, SkinPlan.HEADER_HEIGHT);
        continue;
      }
      SkinPlan.Sprite page = SkinPlan.plan(MenuSkin.builder("adapt:art", kit).build(), window, "", Map.of(), PageTone.LIGHT).sprites().get(0);
      add(pieces, new Piece(page(kit, window), SkinPlan.PAGE, null, page.y(), page.width(), page.height(), null));
      for (int row = 0; row < window.rows(); row++) {
        cellRows.add(window.cellY(row));
        for (int height = 1; row + height <= window.rows(); height++) {
          panel(pieces, kit, window.cellY(row) - SkinPlan.PANEL_REACH, (height * SkinPlan.CELL) + (2 * SkinPlan.PANEL_REACH));
        }
      }
      for (int line = 0; line < 3; line++) {
        storeRows.add(window.inventoryY() - 1 + (line * SkinPlan.CELL));
      }
      storeRows.add(window.hotbarY() - 1);
    }
    storeRows.addAll(cellRows);
    for (int y : cellRows) {
      for (String piece : List.of(SkinPlan.WELL, SkinPlan.BUTTON)) {
        add(pieces, new Piece(cell(kit, piece, y), piece, null, y, SkinPlan.CELL, SkinPlan.CELL, null));
      }
      for (MenuSkin.Tone tone : RIM_TONES) {
        add(pieces, new Piece(rim(kit, tone, y), SkinPlan.RIM, null, y, SkinPlan.CELL, SkinPlan.CELL, tone));
      }
    }
    for (int y : storeRows) {
      add(pieces, new Piece(cell(kit, SkinPlan.STORE, y), SkinPlan.STORE, null, y, SkinPlan.CELL, SkinPlan.CELL, null));
    }
    for (String name : ghosts) {
      for (int y : cellRows) {
        add(pieces, new Piece(ghost(name, y + 1), SkinPlan.GHOST + name, null, y + 1, 16, 16, null));
      }
    }
    return new ArrayList<>(pieces.values());
  }

  /** Every window a skin can be drawn over: the chest of each row count, then the dispenser, the hopper and a station. */
  public static List<SkinPlan.Window> windows() {
    List<SkinPlan.Window> windows = new ArrayList<>();
    for (int rows = 1; rows <= ChestMenu.MAX_ROWS; rows++) {
      windows.add(SkinPlan.Window.chest(rows));
    }
    windows.add(SkinPlan.Window.DISPENSER);
    windows.add(SkinPlan.Window.HOPPER);
    windows.add(SkinPlan.Window.STATION);
    return windows;
  }

  /** The three parts of a panel whose top is {@code y} and which is {@code pixels} tall. */
  private static void panel(Map<String, Piece> pieces, String kit, int y, int pixels) {
    add(pieces, new Piece(panel(kit, LEFT, y, pixels), SkinPlan.PANEL, LEFT, y, PANEL_CAP, pixels, null));
    add(pieces, new Piece(panel(kit, MIDDLE, y, pixels), SkinPlan.PANEL, MIDDLE, y, SkinPlan.CELL, pixels, null));
    add(pieces, new Piece(panel(kit, RIGHT, y, pixels), SkinPlan.PANEL, RIGHT, y, PANEL_CAP, pixels, null));
  }

  private static void add(Map<String, Piece> pieces, Piece piece) {
    pieces.putIfAbsent(piece.key(), piece);
  }

  /**
   * The line tops of a plan's text: the title line, the centre of every chest row and the line a wrapped label runs on
   * to under it.
   */
  public static List<Integer> textRows() {
    List<Integer> rows = new ArrayList<>();
    rows.add(SkinPlan.TITLE_Y);
    for (int row = 0; row < ChestMenu.MAX_ROWS; row++) {
      rows.add(SkinPlan.textY(row));
      if (row < ChestMenu.MAX_ROWS - 1) {
        rows.add(SkinPlan.textY(row) + SkinPlan.LINE_PITCH);
      }
    }
    return rows;
  }
}

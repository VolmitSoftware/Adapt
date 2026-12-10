package art.arcane.adapt.content.menu;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuPaging;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.function.ObjIntConsumer;

/**
 * A built-in chest menu laid out in the coordinates Adapt's menus use: {@code position} runs from -4 (left column) to
 * 4 (right column), rows count from the top. A themed sheet fills every empty slot with Adapt's background panes.
 */
public final class MenuSheet {
  public static final int WIDTH = ChestMenu.COLUMNS;
  private static final int CENTER = WIDTH / 2;
  private static final Id BLACK_PANE = Id.minecraft("black_stained_glass_pane");
  private static final Id GRAY_PANE = Id.minecraft("gray_stained_glass_pane");
  private static final Id LIGHT_GRAY_PANE = Id.minecraft("light_gray_stained_glass_pane");
  private static final int[][] CENTERED_POSITIONS = {
      {},
      {0},
      {-1, 1},
      {-1, 0, 1},
      {-2, -1, 1, 2},
      {-2, -1, 0, 1, 2},
      {-3, -2, -1, 1, 2, 3},
      {-3, -2, -1, 0, 1, 2, 3},
      {-4, -3, -2, -1, 1, 2, 3, 4},
      {-4, -3, -2, -1, 0, 1, 2, 3, 4}
  };

  private static final int CLOSE_POSITION = -4;
  private static final int PREVIOUS_POSITION = -1;
  private static final int PAGE_POSITION = 0;
  private static final int NEXT_POSITION = 1;

  private final boolean themed;
  private final Map<Integer, MenuEntry> entries = new HashMap<>();
  private String title = "";
  private int rows;
  private @Nullable MenuLayout layout;
  private @Nullable Id theme;
  private @Nullable MenuPaging paging;

  private MenuSheet(boolean themed, int rows) {
    this.themed = themed;
    this.rows = rows;
  }

  /** A sheet with Adapt's background panes behind its entries. */
  public static MenuSheet themed(int rows) {
    return new MenuSheet(true, clampRows(rows));
  }

  /** A sheet whose empty slots stay empty. */
  public static MenuSheet plain(int rows) {
    return new MenuSheet(false, clampRows(rows));
  }

  /** The position of entry {@code index} of {@code count} entries spread around the middle column of one row. */
  public static int centeredPosition(int index, int count) {
    int clamped = Math.max(1, Math.min(WIDTH, count));
    return CENTERED_POSITIONS[clamped][Math.max(0, Math.min(clamped - 1, index))];
  }

  public MenuSheet title(String text) {
    this.title = text == null ? "" : text;
    return this;
  }

  public MenuSheet rows(int count) {
    this.rows = clampRows(count);
    return this;
  }

  public MenuSheet layout(MenuLayout newLayout) {
    this.layout = newLayout;
    return this;
  }

  /** The skill whose page theme dresses the menu on native clients; null for Adapt's plain book. */
  public MenuSheet theme(@Nullable Id skill) {
    this.theme = skill;
    return this;
  }

  /** The page {@code page} shows, clamped to the pages {@code total} entries fill at {@code perPage} a page. */
  public static MenuPaging paging(int page, int total, int perPage) {
    int pages = Math.max(1, (Math.max(0, total) + perPage - 1) / Math.max(1, perPage));
    return new MenuPaging(Math.max(0, Math.min(page, pages - 1)), pages, Math.max(0, total));
  }

  /**
   * Records {@code shown} for native clients and, past one page, puts the footer controls of Adapt's chest menus on
   * {@code row}: previous, the page count and next, each turn handing {@code turn} the click and the page to show.
   */
  public MenuSheet pager(int row, MenuPaging shown, PlayerRef viewer, ObjIntConsumer<MenuClick> turn) {
    this.paging = shown;
    if (shown.pages() <= 1) {
      return this;
    }
    int page = shown.page();
    if (page > 0) {
      set(PREVIOUS_POSITION, row, MenuEntry.modelled(Id.minecraft("spectral_arrow"), "gui", "navigation", "previous")
          .name(TextFormat.WHITE + Text.key("adapt.gui.common.previous").resolve(viewer))
          .role(MenuRole.NAVIGATION)
          .hint(MenuHint.navigation("previous"))
          .on(ClickKind.LEFT, (MenuClick click) -> turn.accept(click, page - 1)));
    }
    set(PAGE_POSITION, row, MenuEntry.modelled(Id.minecraft("paper"), "gui", "navigation", "page")
        .name(TextFormat.GRAY + Text.key("adapt.gui.common.page_of").withMarkup("page", String.valueOf(page + 1))
            .withMarkup("pages", String.valueOf(shown.pages())).resolve(viewer))
        .role(MenuRole.INFO)
        .hint(MenuHint.navigation("page-info")));
    if (page < shown.pages() - 1) {
      set(NEXT_POSITION, row, MenuEntry.modelled(Id.minecraft("spectral_arrow"), "gui", "navigation", "next")
          .name(TextFormat.WHITE + Text.key("adapt.gui.common.next").resolve(viewer))
          .role(MenuRole.NAVIGATION)
          .hint(MenuHint.navigation("next"))
          .on(ClickKind.LEFT, (MenuClick click) -> turn.accept(click, page + 1)));
    }
    return this;
  }

  /**
   * Puts the close control in the back slot of {@code row}; native clients and pack pages draw it as their back
   * control.
   */
  public MenuSheet closer(int row, PlayerRef viewer) {
    return set(CLOSE_POSITION, row, MenuEntry.modelled(Id.minecraft("barrier"), "gui", "navigation", "back")
        .name(TextFormat.WHITE + Text.key("adapt.tool.menu.close").resolve(viewer))
        .role(MenuRole.NAVIGATION)
        .hint(MenuHint.navigation("back"))
        .on(ClickKind.LEFT, MenuSheet::close));
  }

  /** Places the entry; a position outside -4..4 is ignored, as is a row below the sheet when it is built. */
  public MenuSheet set(int position, int row, MenuEntry entry) {
    if (position >= -CENTER && position <= CENTER && row >= 0 && row < ChestMenu.MAX_ROWS) {
      entries.put((row * WIDTH) + position + CENTER, entry);
    }
    return this;
  }

  public ChestMenu build() {
    ChestMenu.Builder builder = ChestMenu.builder(title, rows);
    for (int row = 0; row < rows; row++) {
      for (int position = -CENTER; position <= CENTER; position++) {
        MenuEntry entry = entries.get((row * WIDTH) + position + CENTER);
        if (entry == null && themed) {
          entry = MenuEntry.modelled(background(row, position), "gui", "background", backgroundKey(row, position))
              .name(" ").role(MenuRole.DECORATION);
        }
        if (entry != null) {
          builder.set(row, position + CENTER, entry.button());
        }
      }
    }
    if (paging != null) {
      builder.paging(paging);
    }
    return builder.layout(layout).theme(theme).build();
  }

  /** Closes the menu the click came from, if it is still open. */
  public static void close(MenuClick click) {
    MenuSession session = click.session();
    if (session != null && session.isOpen()) {
      session.close();
    }
  }

  /** Builds the sheet and shows it to {@code viewer}. */
  public MenuSession open(PlayerRef viewer) {
    return AdaptApi.platform().menus().open(viewer, build());
  }

  private String backgroundKey(int row, int position) {
    if (row == 0 && rows >= 3) {
      return position % 2 == 0 ? "header-even" : "header-odd";
    }
    if (row == 1 && rows >= 4) {
      return "separator";
    }
    return position % 2 == 0 ? "body-even" : "body-odd";
  }

  private Id background(int row, int position) {
    if (row == 0 && rows >= 3) {
      return position % 2 == 0 ? GRAY_PANE : LIGHT_GRAY_PANE;
    }
    if (row == 1 && rows >= 4) {
      return BLACK_PANE;
    }
    return position % 2 == 0 ? BLACK_PANE : GRAY_PANE;
  }

  private static int clampRows(int count) {
    return Math.max(1, Math.min(ChestMenu.MAX_ROWS, count));
  }
}

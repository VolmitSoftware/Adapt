package art.arcane.adapt.content.golem.gui;

import art.arcane.adapt.client.protocol.PanelTile;
import art.arcane.adapt.client.protocol.PanelView;
import art.arcane.adapt.client.protocol.TileAction;
import art.arcane.adapt.client.server.panel.PanelViews;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuPaging;
import art.arcane.adapt.platform.menu.MenuSkin;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Rebuilds the chest menu and skin a mocked {@link GolemWindow} was given, so tests can read it as a native panel. */
public final class MenuReplay {
  private static final int CENTER = GolemLayout.WIDTH / 2;

  private MenuReplay() {
  }

  public static ChestMenu menu(GolemWindow window) {
    Map<Integer, GolemElement> elements = new HashMap<>();
    String title = "";
    int rows = ChestMenu.MAX_ROWS;
    MenuLayout layout = null;
    MenuPaging paging = null;
    List<String> breadcrumb = List.of();
    String skinId = null;
    Map<String, MenuSkin.Panel> panels = new LinkedHashMap<>();
    Map<String, MenuSkin.Label> labels = new LinkedHashMap<>();
    for (Invocation invocation : Mockito.mockingDetails(window).getInvocations()) {
      String method = invocation.getMethod().getName();
      switch (method) {
        case "setElement", "updateElement" -> {
          int slot = ChestMenu.slot(invocation.<Integer>getArgument(1), invocation.<Integer>getArgument(0) + CENTER);
          GolemElement element = invocation.getArgument(2);
          if (element == null) {
            elements.remove(slot);
          } else {
            elements.put(slot, element);
          }
        }
        case "setTitle" -> title = invocation.getArgument(0);
        case "setViewportHeight" -> rows = invocation.<Integer>getArgument(0);
        case "setLayout" -> layout = invocation.getArgument(0);
        case "setPaging" -> paging = invocation.getArgument(0);
        case "setBreadcrumb" -> breadcrumb = invocation.getArgument(0);
        case "setSkin" -> skinId = invocation.getArgument(0);
        case "addPanel" -> {
          int from = invocation.<Integer>getArgument(1);
          panels.put(invocation.getArgument(0), new MenuSkin.Panel(from + CENTER, invocation.<Integer>getArgument(3),
              invocation.<Integer>getArgument(2) - from + 1, invocation.<Integer>getArgument(4), invocation.getArgument(5), MenuSkin.Tone.PLAIN));
        }
        case "removePanel" -> panels.remove(invocation.<String>getArgument(0));
        case "setLabel" -> {
          String text = invocation.getArgument(4);
          if (text == null) {
            labels.remove(invocation.<String>getArgument(0));
          } else {
            int from = invocation.<Integer>getArgument(1);
            labels.put(invocation.getArgument(0), new MenuSkin.Label(from + CENTER, invocation.<Integer>getArgument(3),
                invocation.<Integer>getArgument(2) - from + 1, text, invocation.getArgument(5), invocation.getArgument(6)));
          }
        }
        default -> {
        }
      }
    }
    ChestMenu.Builder builder = ChestMenu.builder(title, rows);
    for (Map.Entry<Integer, GolemElement> entry : elements.entrySet()) {
      builder.set(entry.getKey(), entry.getValue().button());
    }
    return builder.layout(layout).paging(paging).breadcrumb(breadcrumb).skin(skin(skinId, panels, labels, elements, rows)).build();
  }

  /** The skin the replayed window carries, or null when it set none. */
  public static MenuSkin skin(GolemWindow window) {
    return menu(window).skin();
  }

  /** The cell the replayed skin draws at {@code position}, {@code row}: declared, implied by its button, or null when empty. */
  public static MenuSkin.Cell cell(GolemWindow window, int position, int row) {
    ChestMenu menu = menu(window);
    int slot = ChestMenu.slot(row, position + CENTER);
    return menu.skin().cell(slot, slot < menu.size() ? menu.button(slot) : null);
  }

  private static MenuSkin skin(String id, Map<String, MenuSkin.Panel> panels, Map<String, MenuSkin.Label> labels,
                               Map<Integer, GolemElement> elements, int rows) {
    if (id == null) {
      return null;
    }
    MenuSkin.Builder skin = MenuSkin.builder(id, GolemWindow.KIT);
    for (MenuSkin.Panel panel : panels.values()) {
      skin.panel(panel);
    }
    for (MenuSkin.Label label : labels.values()) {
      skin.label(label.column(), label.row(), label.width(), label.text(), label.tone(), label.align());
    }
    for (Map.Entry<Integer, GolemElement> entry : elements.entrySet()) {
      int slot = entry.getKey();
      if (slot / GolemLayout.WIDTH >= rows) {
        continue;
      }
      GolemElement element = entry.getValue();
      if (element.getCell() != null) {
        skin.cell(slot, element.getCell());
      }
      if (element.getFieldWidth() > 0) {
        skin.field(slot % GolemLayout.WIDTH, slot / GolemLayout.WIDTH, element.getFieldWidth());
      }
    }
    return skin.build();
  }

  public static PanelView view(GolemWindow window) {
    return PanelViews.view(1, 0, menu(window));
  }

  public static PanelTile tile(PanelView view, int position, int row) {
    int slot = ChestMenu.slot(row, position + CENTER);
    return view.tiles().stream().filter((PanelTile tile) -> tile.slot() == slot).findFirst().orElseThrow();
  }

  public static Map<ClickKind, String> actions(PanelTile tile) {
    Map<ClickKind, String> actions = new EnumMap<>(ClickKind.class);
    for (TileAction action : tile.actions()) {
      actions.put(action.click(), action.label());
    }
    return actions;
  }
}

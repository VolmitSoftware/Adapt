package art.arcane.adapt.content.menu;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuSession;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** An open menu that records every in-place update and its close, and clicks its buttons as the viewer. */
public final class RecordingSession implements MenuSession {
  private final PlayerRef viewer;
  private final List<ChestMenu> updates = new ArrayList<>();
  private ChestMenu menu;
  private boolean open = true;

  public RecordingSession(PlayerRef viewer, ChestMenu menu) {
    this.viewer = viewer;
    this.menu = menu;
  }

  /** Clicks the button at {@code slot} of the menu shown now. */
  public void click(int slot, ClickKind kind) {
    MenuButton button = menu.button(slot);
    if (button == null || button.action() == null) {
      throw new AssertionError("nothing to click at slot " + slot);
    }
    button.action().click(new MenuClick(viewer, this, slot, kind));
  }

  /** The slot of the navigation control aimed at {@code target} ("previous", "next", "back", "page-info"), or -1. */
  public static int navigation(ChestMenu menu, String target) {
    for (Map.Entry<Integer, MenuButton> entry : menu.buttons().entrySet()) {
      MenuHint hint = entry.getValue().hint();
      if (hint != null && hint.kind() == MenuHint.Kind.NAVIGATION && target.equals(hint.value())) {
        return entry.getKey();
      }
    }
    return -1;
  }

  /** The menus shown in place, oldest first. */
  public List<ChestMenu> updates() {
    return updates;
  }

  @Override
  public PlayerRef viewer() {
    return viewer;
  }

  @Override
  public ChestMenu menu() {
    return menu;
  }

  @Override
  public boolean isOpen() {
    return open;
  }

  @Override
  public void update(ChestMenu next) {
    updates.add(next);
    menu = next;
  }

  @Override
  public void close() {
    open = false;
  }
}

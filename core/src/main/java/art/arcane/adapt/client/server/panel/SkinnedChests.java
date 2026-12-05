package art.arcane.adapt.client.server.panel;

import art.arcane.adapt.client.protocol.ClientFrame;
import art.arcane.adapt.client.protocol.ServerFrame;
import art.arcane.adapt.client.protocol.SkinView;
import art.arcane.adapt.client.skin.SkinPlan;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuAction;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuHost;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.menu.MenuSkin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Skinned menus for clients with {@code SKINS}: the skin frame goes out first, then the delegate opens the real chest,
 * which the client draws with the skin. Items move through the chest exactly as for any other viewer. Callers hold a
 * {@link Skinned} session, so updates send the changed skin and close callbacks and clicks see that session.
 */
final class SkinnedChests {
  private final MenuHost delegate;
  private final PanelLink link;
  private final ViewerExecutor executor;
  private final Map<UUID, Skinned> open = new ConcurrentHashMap<>();
  private final AtomicInteger ids = new AtomicInteger();

  SkinnedChests(MenuHost delegate, PanelLink link, ViewerExecutor executor) {
    this.delegate = Objects.requireNonNull(delegate, "delegate");
    this.link = Objects.requireNonNull(link, "link");
    this.executor = Objects.requireNonNull(executor, "executor");
  }

  boolean capable(PlayerRef viewer, ChestMenu menu) {
    return menu.skin() != null && link.skins(viewer.uuid());
  }

  /**
   * Opens {@code menu} skinned. Over an open skinned chest of the same size and title the chest hosts update the window in
   * place without a new open-screen packet, so the skin does too: same skin id, a {@code SkinUpdate} when it changed.
   */
  MenuSession open(PlayerRef viewer, ChestMenu menu) {
    Skinned current = open.get(viewer.uuid());
    if (current != null && current.isOpen() && current.menu.size() == menu.size() && current.menu.title().equals(menu.title())) {
      current.update(menu);
      return current;
    }
    Skinned session = new Skinned(viewer, nextId(), menu);
    session.shown = view(session.id, menu);
    link.send(viewer.uuid(), new ServerFrame.SkinOpen(session.shown));
    open.put(viewer.uuid(), session);
    session.chest = delegate.open(viewer, session.bound(menu));
    return session;
  }

  /**
   * Sends {@code skin} for the plain chest window of {@code rows} about to open for {@code viewer} outside a menu: a
   * storage window or a block's container. The client draws it over that window; nothing else is tracked, so the window
   * gets no text input; updates go out under the returned skin id ({@link #reannounce}).
   */
  int announce(PlayerRef viewer, int rows, MenuSkin skin) {
    int id = nextId();
    link.send(viewer.uuid(), new ServerFrame.SkinOpen(new SkinView(id, rows, skin, List.of())));
    return id;
  }

  /** Sends {@code skin} as the new look of the window {@link #announce} opened under {@code id}. */
  void reannounce(PlayerRef viewer, int id, int rows, MenuSkin skin) {
    link.send(viewer.uuid(), new ServerFrame.SkinUpdate(new SkinView(id, rows, skin, List.of())));
  }

  MenuSession current(PlayerRef viewer) {
    if (open.isEmpty()) {
      return null;
    }
    Skinned session = open.get(viewer.uuid());
    return session != null && session.isOpen() ? session : null;
  }

  void input(UUID viewer, ClientFrame.SkinInput input) {
    Skinned session = open.get(viewer);
    if (session == null || session.id != input.skinId()) {
      return;
    }
    executor.execute(session.viewer, () -> {
      if (open.get(viewer) != session || !session.isOpen() || !fieldAt(session.menu.skin(), input.slot())) {
        return;
      }
      MenuButton button = session.menu.button(input.slot());
      MenuHint hint = button == null ? null : button.hint();
      if (hint == null || hint.kind() != MenuHint.Kind.TEXT || hint.input() == null) {
        return;
      }
      hint.input().input(new MenuClick(session.viewer, session, input.slot(), ClickKind.OTHER), input.text());
    }, null);
  }

  void closeAll() {
    for (Skinned session : new ArrayList<>(open.values())) {
      session.close();
    }
    open.clear();
  }

  /** The skin as the client draws it: each field with the text its button's hint holds now. */
  static SkinView view(int id, ChestMenu menu) {
    MenuSkin skin = Objects.requireNonNull(menu.skin(), "skin");
    List<SkinView.SkinField> fields = new ArrayList<>();
    for (MenuSkin.Field field : skin.fields()) {
      MenuButton button = field.slot() < menu.size() ? menu.button(field.slot()) : null;
      MenuHint hint = button == null ? null : button.hint();
      if (hint != null && hint.kind() == MenuHint.Kind.TEXT) {
        fields.add(new SkinView.SkinField(field, hint.value()));
      }
    }
    return new SkinView(id, menu.rows(), SkinPlan.resolved(menu), fields);
  }

  private static boolean fieldAt(MenuSkin skin, int slot) {
    if (skin == null) {
      return false;
    }
    for (MenuSkin.Field field : skin.fields()) {
      if (field.slot() == slot) {
        return true;
      }
    }
    return false;
  }

  private int nextId() {
    return ids.updateAndGet((int current) -> current == Integer.MAX_VALUE ? 1 : current + 1);
  }

  final class Skinned implements MenuSession {
    private final PlayerRef viewer;
    private final int id;
    private ChestMenu menu;
    private SkinView shown;
    private MenuSession chest;

    private Skinned(PlayerRef viewer, int id, ChestMenu menu) {
      this.viewer = viewer;
      this.id = id;
      this.menu = menu;
    }

    /** The menu with its close callback and every action seeing this session instead of the chest's. */
    private ChestMenu bound(ChestMenu source) {
      ChestMenu.Builder builder = source.toBuilder().onClose((MenuSession closed) -> {
        if (closed == chest || chest == null) {
          open.remove(viewer.uuid(), this);
          if (source.onClose() != null) {
            source.onClose().accept(this);
          }
        }
      });
      for (Map.Entry<Integer, MenuButton> entry : source.buttons().entrySet()) {
        MenuButton button = entry.getValue();
        MenuAction action = button.action();
        if (action != null) {
          MenuAction rebound = (MenuClick click) -> action.click(new MenuClick(click.viewer(), this, click.slot(), click.kind()));
          builder.set(entry.getKey(), new MenuButton(button.icon(), rebound, button.hint(), button.meta()));
        }
      }
      return builder.build();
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
      return chest != null && chest.isOpen() && open.get(viewer.uuid()) == this;
    }

    @Override
    public void update(ChestMenu next) {
      menu = next;
      if (!isOpen()) {
        return;
      }
      chest.update(bound(next));
      if (next.skin() == null) {
        return;
      }
      SkinView content = view(id, next);
      if (!content.equals(shown)) {
        shown = content;
        link.send(viewer.uuid(), new ServerFrame.SkinUpdate(content));
      }
    }

    @Override
    public void close() {
      if (chest != null && chest.isOpen()) {
        chest.close();
      }
      open.remove(viewer.uuid(), this);
    }
  }
}

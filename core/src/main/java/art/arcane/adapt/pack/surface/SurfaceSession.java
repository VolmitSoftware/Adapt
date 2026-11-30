package art.arcane.adapt.pack.surface;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.InventoryShift;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuSession;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * One open pack page over a platform {@link SurfaceWindow}. Updates keep the window when its kind and row count stay,
 * sending only changed slots and a title only when it changed; cycling slots step on one scheduled task at a time.
 * Owning thread only.
 */
public final class SurfaceSession implements PackSession {
  private final Host host;
  private final PlayerRef viewer;
  private ChestMenu menu;
  private PackSurface surface;
  private SurfaceWindow window;
  private Map<Integer, SlotFrame.Shown> shown = Map.of();
  private long openedTick;
  private int cycleTicket;
  private boolean finished;

  public SurfaceSession(Host host, PlayerRef viewer, ChestMenu menu, PackSurface surface) {
    this.host = host;
    this.viewer = viewer;
    this.menu = menu;
    this.surface = surface;
  }

  /** What a session needs from its viewer's platform. */
  public interface Host {
    /** True when this viewer gets a canvas window for {@code menu} and {@code surface} now. */
    boolean canvasFor(ChestMenu menu, PackSurface surface);

    /** Opens a canvas window, or returns null when the platform refused or cannot run one. */
    SurfaceWindow openCanvas(int rows, List<TitleRun> title, Map<Integer, SlotFrame.Shown> frame, SurfaceSession owner);

    /** Opens a plain chest window over the live inventory, or returns null when the open was refused. */
    SurfaceWindow openChest(ChestMenu menu, List<TitleRun> title, Map<Integer, SlotFrame.Shown> frame, SurfaceSession owner);

    /** Runs {@code task} on the viewer's thread after {@code delayTicks}. */
    void later(Runnable task, int delayTicks);

    /** The server tick clock. */
    long tick();

    /** The session ended; the platform stops routing to it. */
    void forget(SurfaceSession session);

    /** Starts {@code look}'s cooldown group on the viewer for {@code ticks}, through the item {@code shown} stands for. */
    void cooldown(SlotFrame.Shown shown, SlotLook look, int ticks);

    void warn(String message, Throwable failure);
  }

  /** Takes over {@code previous}'s window; {@code previous} ends without its close callback. */
  public void adopt(SurfaceSession previous) {
    window = previous.window;
    surface = previous.surface;
    shown = previous.shown;
    openedTick = previous.openedTick;
    previous.finished = true;
    previous.cycleTicket++;
    window.owner(this);
  }

  /** Shows {@code next} and {@code nextSurface}, in place when the window allows it. */
  public void render(ChestMenu next, PackSurface nextSurface) {
    boolean canvas = host.canvasFor(next, nextSurface);
    PackSurface shownSurface = canvas ? nextSurface : SlotFrame.withoutLower(nextSurface);
    boolean titleChanged = !shownSurface.title().equals(surface.title());
    boolean keep = window != null && window.isOpen() && window.canvas() == canvas && window.rows() == next.rows()
        && (!titleChanged || window.retitlesInPlace());
    menu = next;
    surface = shownSurface;
    if (keep) {
      Map<Integer, SlotFrame.Shown> frame = SlotFrame.of(next, shownSurface, canvas, ticksOpen());
      for (Integer slot : SlotFrame.changed(shown, frame)) {
        window.set(slot, frame.get(slot));
      }
      shown = frame;
      if (titleChanged) {
        window.retitle(shownSurface.title());
      } else {
        window.flush();
      }
    } else {
      replaceWindow(canvas);
    }
    scheduleCycle();
  }

  private void replaceWindow(boolean canvas) {
    SurfaceWindow previous = window;
    if (previous != null && previous.isOpen()) {
      previous.retire(!canvas);
    }
    openedTick = host.tick();
    Map<Integer, SlotFrame.Shown> frame = SlotFrame.of(menu, surface, canvas, 0L);
    window = canvas ? host.openCanvas(menu.rows(), surface.title(), frame, this) : null;
    if (window == null && (!canvas || !host.canvasFor(menu, surface))) {
      surface = SlotFrame.withoutLower(surface);
      frame = SlotFrame.of(menu, surface, false, 0L);
      window = host.openChest(menu, surface.title(), frame, this);
    }
    shown = frame;
    if (window != null) {
      return;
    }
    if (previous != null && previous.isOpen()) {
      previous.retire(true);
      previous.close();
    }
    finish(previous != null);
  }

  private void scheduleCycle() {
    int ticket = ++cycleTicket;
    if (finished || surface.cycles().isEmpty()) {
      return;
    }
    long wait = SlotFrame.untilNextFrame(surface.cycles(), ticksOpen());
    host.later(() -> {
      if (ticket == cycleTicket && isOpen()) {
        stepCycles();
      }
    }, (int) Math.max(1L, Math.min(Integer.MAX_VALUE, wait)));
  }

  private void stepCycles() {
    Map<Integer, SlotFrame.Shown> frame = SlotFrame.of(menu, surface, window.canvas(), ticksOpen());
    for (Integer slot : SlotFrame.changed(shown, frame)) {
      window.set(slot, frame.get(slot));
    }
    shown = frame;
    window.flush();
    scheduleCycle();
  }

  private long ticksOpen() {
    return Math.max(0L, host.tick() - openedTick);
  }

  /** A click on {@code windowSlot} of {@code source}; ignored unless it is this session's window. */
  public void clicked(SurfaceWindow source, int windowSlot, ClickKind kind) {
    if (source != window || finished) {
      return;
    }
    MenuButton button = SlotFrame.button(menu, surface, windowSlot);
    if (button == null || !button.clickable()) {
      return;
    }
    try {
      button.action().click(new MenuClick(viewer, this, windowSlot, kind));
    } catch (RuntimeException failure) {
      host.warn("Pack menu click failed", failure);
    }
  }

  /** A shift-click on {@code inventorySlot} of the viewer's own inventory under {@code source}; see {@link InventoryShift}. */
  public void shifted(SurfaceWindow source, int inventorySlot) {
    InventoryShift handler = menu.inventoryShift();
    if (source != window || finished || handler == null || inventorySlot < 0) {
      return;
    }
    try {
      handler.shifted(this, inventorySlot);
    } catch (RuntimeException failure) {
      host.warn("Pack menu inventory shift failed", failure);
    }
  }

  /** {@code source} closed; ends the session with its close callback when it is this session's window. */
  public void closed(SurfaceWindow source) {
    if (source == window) {
      finish(true);
    }
  }

  private void finish(boolean callback) {
    if (finished) {
      return;
    }
    finished = true;
    cycleTicket++;
    host.forget(this);
    Consumer<MenuSession> onClose = menu.onClose();
    if (callback && onClose != null) {
      try {
        onClose.accept(this);
      } catch (RuntimeException failure) {
        host.warn("Pack menu close callback failed", failure);
      }
    }
  }

  /** Closes the window without its close callback, for a prompt that takes the screen. */
  public void putAway() {
    if (window != null && window.isOpen()) {
      window.retire(true);
      window.close();
    }
    finish(false);
  }

  /** The window on show, or null before the first render. */
  public SurfaceWindow window() {
    return window;
  }

  @Override
  public void update(ChestMenu next, PackSurface nextSurface) {
    SlotFrame.check(next, nextSurface);
    if (isOpen()) {
      render(next, nextSurface);
    }
  }

  @Override
  public void update(ChestMenu next) {
    update(next, surface);
  }

  @Override
  public PackSurface surface() {
    return surface;
  }

  @Override
  public void oneShot(PackSlot slot, int ticks) {
    SlotLook look = surface.look(slot);
    SlotFrame.Shown item = shown.get(slot.clickSlot(menu.size()));
    if (!isOpen() || look == null || look.cooldownGroup() == null || item == null) {
      return;
    }
    host.cooldown(item, look, ticks);
  }

  @Override
  public boolean lowerSlots() {
    return window != null && window.canvas();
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
    return !finished && window != null && window.isOpen();
  }

  @Override
  public void close() {
    if (finished) {
      return;
    }
    if (window != null && window.isOpen()) {
      window.close();
    }
    finish(true);
  }
}

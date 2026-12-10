package art.arcane.adapt.engine.gui;

import art.arcane.adapt.api.internal.MenuPrompts;
import art.arcane.adapt.platform.entity.PlayerRef;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The routine the core installs as the {@link MenuPrompts} port. Native clients type into the menu's own field (a TEXT
 * or NUMBER {@code MenuHint}), so a prompt for them never reaches chat and only shows the menu again through
 * {@code cancelled}. Everyone else gets the {@link DialogPrompts} the platform installed, or chat where there are none.
 */
public final class Prompts implements MenuPrompts {
  private static final MenuPrompts LIVE = new MenuPrompts() {
    @Override
    public boolean available(PlayerRef viewer) {
      return MenuPrompts.current().available(viewer);
    }

    @Override
    public void text(PlayerRef viewer, String title, String current, int maxLength, Consumer<String> answer, Runnable cancelled) {
      MenuPrompts.current().text(viewer, title, current, maxLength, answer, cancelled);
    }

    @Override
    public void number(PlayerRef viewer, String title, double current, Double min, Double max, Double step,
                       DoubleConsumer answer, Runnable cancelled) {
      MenuPrompts.current().number(viewer, title, current, min, max, step, answer, cancelled);
    }

    @Override
    public void choice(PlayerRef viewer, String title, List<String> options, int current, IntConsumer answer,
                       Runnable cancelled) {
      MenuPrompts.current().choice(viewer, title, options, current, answer, cancelled);
    }
  };

  private final Predicate<PlayerRef> nativeFields;
  private final Supplier<? extends MenuPrompts> dialogs;
  private final ChatPrompts chat;

  /**
   * {@code nativeFields} is true for viewers whose client types into menu fields itself; {@code dialogs} gives the
   * installed dialog prompts or null; {@code chat} is the last resort and may be null where nothing listens to chat.
   */
  public Prompts(Predicate<PlayerRef> nativeFields, Supplier<? extends MenuPrompts> dialogs, ChatPrompts chat) {
    this.nativeFields = Objects.requireNonNull(nativeFields, "nativeFields");
    this.dialogs = Objects.requireNonNull(dialogs, "dialogs");
    this.chat = chat;
  }

  /** Prompts that always use the routine installed at call time, for hosts built before the core starts. */
  public static MenuPrompts live() {
    return LIVE;
  }

  @Override
  public boolean available(PlayerRef viewer) {
    return route(viewer) != null;
  }

  @Override
  public void text(PlayerRef viewer, String title, String current, int maxLength, Consumer<String> answer, Runnable cancelled) {
    MenuPrompts target = route(viewer);
    if (target == null) {
      cancelled.run();
      return;
    }
    target.text(viewer, title, current == null ? "" : current, maxLength, answer, cancelled);
  }

  @Override
  public void number(PlayerRef viewer, String title, double current, Double min, Double max, Double step,
                     DoubleConsumer answer, Runnable cancelled) {
    MenuPrompts target = route(viewer);
    if (target == null) {
      cancelled.run();
      return;
    }
    target.number(viewer, title, current, min, max, step, answer, cancelled);
  }

  @Override
  public void choice(PlayerRef viewer, String title, List<String> options, int current, IntConsumer answer,
                     Runnable cancelled) {
    MenuPrompts target = route(viewer);
    if (target == null) {
      cancelled.run();
      return;
    }
    target.choice(viewer, title, options, current, answer, cancelled);
  }

  private MenuPrompts route(PlayerRef viewer) {
    if (viewer == null || !viewer.isOnline() || nativeFields.test(viewer)) {
      return null;
    }
    MenuPrompts dialog = dialogs.get();
    if (dialog != null && dialog.available(viewer)) {
      return dialog;
    }
    return chat != null && chat.available(viewer) ? chat : null;
  }
}

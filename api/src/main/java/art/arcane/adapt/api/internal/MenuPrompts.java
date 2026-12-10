package art.arcane.adapt.api.internal;

import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;

/**
 * Typed input a chest window cannot take. {@link #current()} is the routine every menu uses: native clients type into
 * the menu's own fields, so they only get their menu back; everyone else gets Dialogs where the platform has them and
 * chat where it does not. A Dialog opens over the open window, which stays open; chat puts the window away first.
 * Exactly one of the answer or {@code cancelled} runs afterwards on the viewer's owning thread, and the caller shows
 * its menu again from both.
 */
@ApiStatus.Internal
public interface MenuPrompts {
  /** Cancels every prompt; used while no core runs. */
  MenuPrompts NONE = new MenuPrompts() {
    @Override
    public boolean available(PlayerRef viewer) {
      return false;
    }

    @Override
    public void text(PlayerRef viewer, String title, String current, int maxLength, Consumer<String> answer, Runnable cancelled) {
      cancelled.run();
    }

    @Override
    public void number(PlayerRef viewer, String title, double current, Double min, Double max, Double step,
                       DoubleConsumer answer, Runnable cancelled) {
      cancelled.run();
    }

    @Override
    public void choice(PlayerRef viewer, String title, List<String> options, int current, IntConsumer answer,
                       Runnable cancelled) {
      cancelled.run();
    }
  };

  /** The routine the running core installed, or {@link #NONE}. */
  static MenuPrompts current() {
    return Engine.port(MenuPrompts.class, NONE);
  }

  /** False when the viewer can be shown no prompt. */
  boolean available(PlayerRef viewer);

  void text(PlayerRef viewer, String title, String current, int maxLength, Consumer<String> answer, Runnable cancelled);

  /** {@code min}, {@code max} and {@code step} may be null when unknown. */
  void number(PlayerRef viewer, String title, double current, Double min, Double max, Double step, DoubleConsumer answer,
              Runnable cancelled);

  /** Picks one of {@code options}; the answer is its index. */
  void choice(PlayerRef viewer, String title, List<String> options, int current, IntConsumer answer, Runnable cancelled);
}

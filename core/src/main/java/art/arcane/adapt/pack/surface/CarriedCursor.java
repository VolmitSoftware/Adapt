package art.arcane.adapt.pack.surface;

import java.util.function.BooleanSupplier;

/**
 * Keeps the stack on a viewer's cursor while a pack window is replaced by a new one, as when a new title needs a new
 * window: closing the old window would put the stack back in the inventory, so it is taken off first and put on the
 * new window's cursor, or stowed in the inventory when no window opened.
 */
public final class CarriedCursor {
  private CarriedCursor() {
  }

  /** One viewer's cursor and inventory, {@code T} being the platform's item stack. */
  public interface Hand<T> {
    /** Takes the stack off the cursor of the open window, or returns null when the cursor is empty. */
    T take();

    /** Puts {@code item} on the cursor of the window now open. */
    void put(T item);

    /** Gives {@code item} back to the inventory, dropping what does not fit. */
    void stow(T item);
  }

  /** Runs {@code open} with the cursor's stack held aside and returns what {@code open} returned. */
  public static <T> boolean carry(Hand<T> hand, BooleanSupplier open) {
    T item = hand.take();
    if (item == null) {
      return open.getAsBoolean();
    }
    boolean opened = false;
    try {
      opened = open.getAsBoolean();
    } finally {
      if (opened) {
        hand.put(item);
      } else {
        hand.stow(item);
      }
    }
    return opened;
  }
}

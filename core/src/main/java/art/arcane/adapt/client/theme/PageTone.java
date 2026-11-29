package art.arcane.adapt.client.theme;

import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Whether the book is drawn on light or dark paper. Code that draws or derives colours reads {@link #current()}: the
 * tone a caller opened on this thread with {@link #open(PageTone)}, else the tone the client shows (light on a server).
 * A server builds each viewer's page inside that viewer's tone; the pack bake draws each variant inside its own.
 */
public enum PageTone {
  LIGHT,
  DARK;

  private static final ThreadLocal<PageTone> OPENED = new ThreadLocal<>();
  private static volatile PageTone shown = LIGHT;

  /** The tone this thread draws in. */
  public static PageTone current() {
    PageTone opened = OPENED.get();
    return opened == null ? shown : opened;
  }

  /** Whether this thread draws on dark paper. */
  public static boolean dark() {
    return current() == DARK;
  }

  /** The tone threads that opened none draw in; the client sets it from the player's choice. */
  public static void show(PageTone tone) {
    shown = tone == null ? LIGHT : tone;
  }

  /** Draws in {@code tone} on this thread until the scope closes, which restores the tone before it. */
  public static Scope open(PageTone tone) {
    PageTone previous = OPENED.get();
    OPENED.set(tone == null ? LIGHT : tone);
    return new Scope(previous);
  }

  /** {@code work}'s result, computed in {@code tone}. */
  public static <T> T call(PageTone tone, Supplier<T> work) {
    try (Scope ignored = open(tone)) {
      return work.get();
    }
  }

  /** The tone named {@code value} in any case, or empty. */
  public static Optional<PageTone> parse(String value) {
    if (value == null) {
      return Optional.empty();
    }
    try {
      return Optional.of(valueOf(value.trim().toUpperCase(Locale.ROOT)));
    } catch (IllegalArgumentException unknown) {
      return Optional.empty();
    }
  }

  /** An open tone; closing it restores the tone that was open before. */
  public static final class Scope implements AutoCloseable {
    private final PageTone previous;

    private Scope(PageTone previous) {
      this.previous = previous;
    }

    @Override
    public void close() {
      if (previous == null) {
        OPENED.remove();
      } else {
        OPENED.set(previous);
      }
    }
  }
}

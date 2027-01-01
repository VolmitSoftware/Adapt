package art.arcane.adapt.platform.event;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongSupplier;

/**
 * Names the handlers behind slow posts without timing every handler. At most once per {@link #REARM_NANOS}, a post that
 * reaches {@link #SLOW_POST_NANOS} has the next {@link #TIMED_POSTS} posts of its event and priority time each handler.
 * Other slow posts in that time are not kept.
 *
 * <p>Samples are single wall times, including any pause and any event the handler posted, and never scaled to a total.
 */
@ApiStatus.Internal
public final class SlowPosts {
  static final long SLOW_POST_NANOS = 2_000_000L;
  static final long SLOW_HANDLER_NANOS = 250_000L;
  static final int TIMED_POSTS = 4;
  static final long REARM_NANOS = 1_000_000_000L;
  private static final int CAPACITY = 64;

  private final LongSupplier clock;
  private final Deque<Sample> samples = new ArrayDeque<>(CAPACITY);

  SlowPosts(LongSupplier clock) {
    this.clock = clock;
  }

  /** The samples of {@code bus}. Read them here, as they are not part of the bus's own API. */
  public static SlowPosts of(AdaptEventBus bus) {
    return bus.slowPosts();
  }

  /** A listener running several handlers of its own, which it can time one by one. */
  public interface Group extends EventListener<AdaptEvent> {
    void handle(AdaptEvent event, @Nullable Timer timer) throws Exception;

    @Override
    default void handle(AdaptEvent event) throws Exception {
      handle(event, null);
    }
  }

  /** Decides which posts of one event and priority are timed handler by handler. */
  final class Watch {
    private final AtomicInteger remaining = new AtomicInteger();
    private boolean armed;
    private long armedAt;

    /** A timer when this post is to be timed, else null. */
    @Nullable Timer begin(Class<? extends AdaptEvent> event) {
      return remaining.get() > 0 && remaining.getAndDecrement() > 0 ? new Timer(event) : null;
    }

    void end(Class<? extends AdaptEvent> event, @Nullable EventPriority priority, @Nullable Timer timer, long started) {
      long now = clock.getAsLong();
      long nanos = now - started;
      if (nanos >= SLOW_POST_NANOS && (arm(now) || timer != null)) {
        keep(event, priority, null, nanos);
      }
    }

    private synchronized boolean arm(long now) {
      if (armed && now - armedAt < REARM_NANOS) {
        return false;
      }
      armed = true;
      armedAt = now;
      remaining.set(TIMED_POSTS);
      return true;
    }
  }

  /** Times the handlers of one post. */
  public final class Timer {
    private final Class<? extends AdaptEvent> event;

    private Timer(Class<? extends AdaptEvent> event) {
      this.event = event;
    }

    public long start() {
      return clock.getAsLong();
    }

    /** Keeps the time since {@code started} when the handler was slow. */
    public void handled(Object handler, EventPriority priority, long started) {
      long nanos = clock.getAsLong() - started;
      if (nanos >= SLOW_HANDLER_NANOS) {
        keep(event, priority, handler instanceof HandlerMethod method ? method.describe() : handler.getClass().getName(),
            nanos);
      }
    }
  }

  /**
   * One slow post or handler.
   *
   * @param priority the priority that ran, or null for a post of every priority
   * @param handler the slow handler, or null when the sample is the whole post
   */
  public record Sample(long atMillis, String event, @Nullable EventPriority priority, @Nullable String handler,
                       long nanos) {
    @Override
    public String toString() {
      return String.format(Locale.US, "%.2fms %s%s%s", nanos / 1_000_000D, event, priority == null ? "" : " " + priority,
          handler == null ? "" : " " + handler);
    }
  }

  /** The latest samples, newest first. */
  public List<Sample> recent(int limit) {
    synchronized (samples) {
      return new ArrayList<>(samples).subList(0, Math.min(Math.max(0, limit), samples.size()));
    }
  }

  public void clear() {
    synchronized (samples) {
      samples.clear();
    }
  }

  private void keep(Class<? extends AdaptEvent> event, @Nullable EventPriority priority, @Nullable String handler, long nanos) {
    Sample sample = new Sample(System.currentTimeMillis(), event.getSimpleName(), priority, handler, nanos);
    synchronized (samples) {
      if (samples.size() == CAPACITY) {
        samples.removeLast();
      }
      samples.addFirst(sample);
    }
  }
}

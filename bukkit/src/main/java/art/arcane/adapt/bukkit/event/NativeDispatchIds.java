package art.arcane.adapt.bukkit.event;

import art.arcane.adapt.platform.event.AdaptEvent;
import org.bukkit.event.Event;

/**
 * Maps a native Bukkit event object to one core dispatch id for as long as its dispatch runs, so the core events the
 * bridge builds for each priority of that native event share {@link AdaptEvent#dispatchId()}.
 *
 * <p>Bukkit fires every priority of an event on the thread that called it, and an event fired from a handler finishes
 * before the outer one moves on, so the events open on a thread form a stack. An event is pushed when it first needs
 * an id and popped when the bridge's last listener for it ran ({@link #end}). Nested events never push an open event
 * out, however many there are. Finding or ending an event also drops everything opened after it: those were nested
 * in it and are done. Only a stack deeper than {@link #CAPACITY}, which takes listeners missing their end, drops the
 * oldest entry.
 */
final class NativeDispatchIds {
  private static final int CAPACITY = 64;
  private static final ThreadLocal<NativeDispatchIds> LOCAL = ThreadLocal.withInitial(NativeDispatchIds::new);

  private final Event[] events = new Event[CAPACITY];
  private final long[] ids = new long[CAPACITY];
  private int size;

  private NativeDispatchIds() {
  }

  /** The id of {@code event}'s dispatch on this thread, taking a fresh one when the event is not open. */
  static long of(Event event) {
    return LOCAL.get().open(event);
  }

  /** Closes {@code event}'s dispatch on this thread; firing the same object again takes a fresh id. */
  static void end(Event event) {
    LOCAL.get().close(event);
  }

  private long open(Event event) {
    int at = find(event);
    if (at >= 0) {
      truncate(at + 1);
      return ids[at];
    }
    if (size == CAPACITY) {
      System.arraycopy(events, 1, events, 0, CAPACITY - 1);
      System.arraycopy(ids, 1, ids, 0, CAPACITY - 1);
      size--;
    }
    long id = AdaptEvent.newDispatchId();
    events[size] = event;
    ids[size] = id;
    size++;
    return id;
  }

  private void close(Event event) {
    int at = find(event);
    if (at >= 0) {
      truncate(at);
    }
  }

  private int find(Event event) {
    for (int i = size - 1; i >= 0; i--) {
      if (events[i] == event) {
        return i;
      }
    }
    return -1;
  }

  private void truncate(int length) {
    for (int i = length; i < size; i++) {
      events[i] = null;
    }
    size = length;
  }
}

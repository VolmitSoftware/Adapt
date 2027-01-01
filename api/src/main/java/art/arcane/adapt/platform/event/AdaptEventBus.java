package art.arcane.adapt.platform.event;

import art.arcane.adapt.platform.event.LearnerRoutes.Gates;
import art.arcane.adapt.platform.event.LearnerRoutes.Route;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Adapt's gameplay event bus.
 *
 * <p>Ordering: handlers run by {@link EventPriority} (LOWEST first), then in registration order. A
 * handler registered for a supertype (for example the entity damage event) also receives subtypes
 * (the by-entity damage event), merged into the same order, as Bukkit does.
 *
 * <p>Cancellation: a handler with {@code ignoreCancelled} is skipped while the event reports
 * cancelled at the moment that handler's turn comes.
 *
 * <p>Errors: a throwing handler is reported to the {@link EventErrorHandler} and the remaining
 * handlers still run. {@link VirtualMachineError}s are rethrown.
 *
 * <p>Threading: registration is synchronised; posting may happen on several threads at once (Folia
 * regions). It is lock-free, except for a short lookup when an addon posts an event class of its own.
 * Posting allocates nothing once the handler table and any player routes are built. Tables are rebuilt
 * lazily after registrations change.
 */
@ApiStatus.AvailableSince("1.0.0")
public final class AdaptEventBus {
  private static final Registration[] NO_HANDLERS = new Registration[0];
  private static final int PRIORITY_COUNT = EventPriority.values().length;
  private static final Comparator<Registration> ORDER = Comparator
      .comparingInt((Registration registration) -> registration.priority.ordinal())
      .thenComparingLong(registration -> registration.sequence);
  private static final ThreadLocal<AdaptEvent[]> DISPATCHING = ThreadLocal.withInitial(() -> new AdaptEvent[1]);

  private final Object lock = new Object();
  private final Map<Class<?>, List<Registration>> byType = new HashMap<>();
  private final Map<Object, List<Registration>> byOwner = new IdentityHashMap<>();
  private final ConcurrentHashMap<Class<?>, Table> tables = new ConcurrentHashMap<>();
  /** Tables of event classes from other loaders, guarded by {@link #lock}. Weak so an addon that is gone can unload. */
  private final Map<Class<?>, Table> addonTables = new WeakHashMap<>();
  private final List<Consumer<Class<? extends AdaptEvent>>> registrationListeners = new CopyOnWriteArrayList<>();
  private final LongSupplier clock;
  private final SlowPosts slowPosts;
  private volatile EventErrorHandler errorHandler;
  private long nextSequence;

  /** Creates an empty bus that reports handler failures to {@code errorHandler}. */
  public AdaptEventBus(EventErrorHandler errorHandler) {
    this(errorHandler, System::nanoTime);
  }

  AdaptEventBus(EventErrorHandler errorHandler, LongSupplier clock) {
    this.errorHandler = Objects.requireNonNull(errorHandler, "errorHandler");
    this.clock = clock;
    this.slowPosts = new SlowPosts(clock);
  }

  /** Replaces the handler that receives failures from now on. */
  public void setErrorHandler(EventErrorHandler handler) {
    this.errorHandler = Objects.requireNonNull(handler, "handler");
  }

  /**
   * Registers a handler for {@code type} and its subtypes. Any thread; posts that start after this call
   * returns include the handler.
   *
   * @param owner groups handlers for {@link #unregisterAll(Object)} and {@link #subscriptions(Object)}, compared
   *              by identity
   * @param ignoreCancelled true to skip the handler while the event is cancelled
   * @return the registration, which removes this one handler
   */
  public <E extends AdaptEvent> Subscription register(Object owner, Class<E> type, EventPriority priority,
                                                      boolean ignoreCancelled, EventListener<? super E> listener) {
    return register(owner, type, priority, ignoreCancelled, listener, null);
  }

  /** As above, naming {@code method} in the samples of {@link #slowPosts()}. */
  <E extends AdaptEvent> Subscription register(Object owner, Class<E> type, EventPriority priority,
                                               boolean ignoreCancelled, EventListener<? super E> listener,
                                               @Nullable HandlerMethod method) {
    Objects.requireNonNull(owner, "owner");
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(priority, "priority");
    Objects.requireNonNull(listener, "listener");
    @SuppressWarnings("unchecked")
    EventListener<AdaptEvent> erased = (EventListener<AdaptEvent>) (EventListener<?>) listener;
    Registration registration;
    synchronized (lock) {
      registration = new Registration(this, owner, type, priority, ignoreCancelled, erased, method, nextSequence++);
      byType.computeIfAbsent(type, ignored -> new ArrayList<>()).add(registration);
      byOwner.computeIfAbsent(owner, ignored -> new ArrayList<>()).add(registration);
      dropTables(type);
    }
    notifyRegistration(type);
    return registration;
  }

  /** Registers with {@code ignoreCancelled = true}, Adapt's default for cancellable events. */
  public <E extends AdaptEvent> Subscription register(Object owner, Class<E> type, EventPriority priority,
                                                      EventListener<? super E> listener) {
    return register(owner, type, priority, true, listener);
  }

  /** Registers at {@link EventPriority#NORMAL} with {@code ignoreCancelled = true}. */
  public <E extends AdaptEvent> Subscription register(Object owner, Class<E> type, EventListener<? super E> listener) {
    return register(owner, type, EventPriority.NORMAL, true, listener);
  }

  /** Removes every handler the owner registered. Returns how many were removed. */
  public int unregisterAll(Object owner) {
    List<Registration> owned;
    synchronized (lock) {
      owned = byOwner.remove(owner);
      if (owned == null) {
        return 0;
      }
      for (Registration registration : owned) {
        registration.active = false;
        removeFromType(registration);
        dropTables(registration.type);
      }
    }
    List<Class<? extends AdaptEvent>> notified = new ArrayList<>();
    for (Registration registration : owned) {
      if (!notified.contains(registration.type)) {
        notified.add(registration.type);
        notifyRegistration(registration.type);
      }
    }
    return owned.size();
  }

  /** Removes every handler of every owner, then reports {@link AdaptEvent} to the registration listeners. */
  public void clear() {
    synchronized (lock) {
      for (List<Registration> registrations : byType.values()) {
        for (Registration registration : registrations) {
          registration.active = false;
        }
      }
      byType.clear();
      byOwner.clear();
      tables.clear();
      addonTables.clear();
    }
    notifyRegistration(AdaptEvent.class);
  }

  /**
   * Called after handlers for an event type are added or removed, outside the bus lock, on the thread
   * that changed them. {@link #clear()} reports {@link AdaptEvent}. A bridge uses it to subscribe to
   * native events only while some handler would receive them: every posted class assignable to the
   * reported type may have a new {@link #priorityMask}.
   */
  public void addRegistrationListener(Consumer<Class<? extends AdaptEvent>> listener) {
    registrationListeners.add(Objects.requireNonNull(listener, "listener"));
  }

  /** Removes a listener added with {@link #addRegistrationListener(java.util.function.Consumer)}. */
  public void removeRegistrationListener(Consumer<Class<? extends AdaptEvent>> listener) {
    registrationListeners.remove(listener);
  }

  /** Snapshot of the owner's active registrations, empty when it has none. */
  public Collection<Subscription> subscriptions(Object owner) {
    synchronized (lock) {
      List<Registration> owned = byOwner.get(owner);
      return owned == null ? List.of() : List.copyOf(owned);
    }
  }

  /** True when a handler would receive an event of exactly this class. Bridges use it to skip translation. */
  public boolean hasListeners(Class<? extends AdaptEvent> eventClass) {
    return table(eventClass).handlers.length > 0;
  }

  /** True when a handler at this priority would receive an event of exactly this class. */
  public boolean hasListeners(Class<? extends AdaptEvent> eventClass, EventPriority priority) {
    return (table(eventClass).priorityMask & priority.bit()) != 0;
  }

  /** Bit set of priorities with handlers for this class, bit {@code n} for {@code EventPriority.values()[n]}. */
  public int priorityMask(Class<? extends AdaptEvent> eventClass) {
    return table(eventClass).priorityMask;
  }

  /**
   * Bit set of priorities with at least one handler that also receives cancelled events. A bridge
   * skips translating an already cancelled native event at a priority whose bit is clear.
   */
  public int receivesCancelledMask(Class<? extends AdaptEvent> eventClass) {
    return table(eventClass).receivesCancelledMask;
  }

  /** Dispatches to every priority. Returns the event for chaining. */
  public <E extends AdaptEvent> E post(E event) {
    Table table = table(event.getClass());
    dispatch(table, 0, table.handlers.length, event, null);
    return event;
  }

  /**
   * Dispatches only the handlers of one priority. A Bukkit bridge listening at each Bukkit priority
   * uses this so Adapt handlers interleave with other plugins by priority.
   */
  public <E extends AdaptEvent> E post(E event, EventPriority priority) {
    Table table = table(event.getClass());
    int ordinal = priority.ordinal();
    dispatch(table, table.starts[ordinal], table.starts[ordinal + 1], event, priority);
    return event;
  }

  /** Recent posts and handlers that took long enough to notice in a tick. */
  SlowPosts slowPosts() {
    return slowPosts;
  }

  /** The event whose handlers are running on this thread, innermost first; null outside a dispatch. */
  public static @Nullable AdaptEvent dispatching() {
    return DISPATCHING.get()[0];
  }

  private void dispatch(Table table, int from, int to, AdaptEvent event, @Nullable EventPriority priority) {
    if (from >= to) {
      return;
    }
    AdaptEvent[] current = DISPATCHING.get();
    AdaptEvent outer = current[0];
    current[0] = event;
    SlowPosts.Watch watch = table.watches[priority == null ? PRIORITY_COUNT : priority.ordinal()];
    SlowPosts.Timer timer = watch.begin(event.getClass());
    long started = clock.getAsLong();
    try {
      dispatchHandlers(table, from, to, event, timer);
    } finally {
      current[0] = outer;
      watch.end(event.getClass(), priority, timer, started);
    }
  }

  private void dispatchHandlers(Table table, int from, int to, AdaptEvent event, SlowPosts.@Nullable Timer timer) {
    Registration[] handlers = table.handlers;
    Cancellable cancellable = event instanceof Cancellable c ? c : null;
    boolean probe = event.protectionProbe();
    Gates gates = probe ? null : table.gates;
    Route first = gates == null ? null : gates.first(event);
    Route second = first == null ? null : gates.second(event);
    boolean routed = second != null;
    int firstAt = 0;
    int secondAt = 0;
    for (int i = from; i < to; i++) {
      if (probe) {
        i = table.probes[i];
      } else if (routed && first.current() && second.current()) {
        firstAt = first.seek(firstAt, i);
        secondAt = second.seek(secondAt, i);
        i = Math.min(gates.open(i), Math.min(first.handler(firstAt), second.handler(secondAt)));
      }
      if (i >= to) {
        break;
      }
      Registration registration = handlers[i];
      if (!registration.active) {
        // The removed handler may have been the one that records for skipped players, so the rest check for themselves.
        routed = false;
        continue;
      }
      if (cancellable != null && registration.ignoreCancelled && cancellable.isCancelled()) {
        // Only a handler receiving cancelled events can undo cancellation. Recheck after it runs.
        i = table.cancelled[i] - 1;
        continue;
      }
      long started = timer == null ? 0L : timer.start();
      try {
        if (timer != null && registration.listener instanceof SlowPosts.Group group) {
          group.handle(event, timer);
        } else {
          registration.listener.handle(event);
        }
      } catch (VirtualMachineError fatal) {
        throw fatal;
      } catch (Throwable error) {
        reportFailure(registration.owner, event, error);
      }
      if (timer != null) {
        timer.handled(registration.method == null ? registration.owner : registration.method, registration.priority, started);
      }
    }
  }

  private void notifyRegistration(Class<? extends AdaptEvent> type) {
    for (Consumer<Class<? extends AdaptEvent>> listener : registrationListeners) {
      try {
        listener.accept(type);
      } catch (VirtualMachineError fatal) {
        throw fatal;
      } catch (Throwable error) {
        reportFailure(listener, null, error);
      }
    }
  }

  private void reportFailure(Object owner, AdaptEvent event, Throwable error) {
    try {
      errorHandler.handlerFailed(owner, event, error);
    } catch (VirtualMachineError fatal) {
      throw fatal;
    } catch (Throwable ignored) {
      // A failing error handler must not break dispatch.
    }
  }

  private Table table(Class<?> eventClass) {
    Table table = tables.get(eventClass);
    if (table != null) {
      return table;
    }
    boolean own = eventClass.getClassLoader() == AdaptEventBus.class.getClassLoader();
    Map<Class<?>, Table> known = own ? tables : addonTables;
    synchronized (lock) {
      table = known.get(eventClass);
      if (table == null) {
        table = bake(eventClass);
        known.put(eventClass, table);
      }
      return table;
    }
  }

  private Table bake(Class<?> eventClass) {
    List<Registration> matched = new ArrayList<>();
    for (Map.Entry<Class<?>, List<Registration>> entry : byType.entrySet()) {
      if (entry.getKey().isAssignableFrom(eventClass)) {
        matched.addAll(entry.getValue());
      }
    }
    if (matched.isEmpty()) {
      return Table.EMPTY;
    }
    matched.sort(ORDER);
    Registration[] handlers = matched.toArray(NO_HANDLERS);
    int[] starts = new int[PRIORITY_COUNT + 1];
    int mask = 0;
    int cancelledMask = 0;
    int index = 0;
    for (int ordinal = 0; ordinal < PRIORITY_COUNT; ordinal++) {
      starts[ordinal] = index;
      while (index < handlers.length && handlers[index].priority.ordinal() == ordinal) {
        if (!handlers[index].ignoreCancelled) {
          cancelledMask |= EventPriority.at(ordinal).bit();
        }
        index++;
      }
      if (index > starts[ordinal]) {
        mask |= EventPriority.at(ordinal).bit();
      }
    }
    starts[PRIORITY_COUNT] = handlers.length;
    int[] probes = new int[handlers.length];
    int[] cancelled = new int[handlers.length];
    int probe = handlers.length;
    int receivesCancelled = handlers.length;
    EventListener<?>[] listeners = new EventListener<?>[handlers.length];
    for (int i = handlers.length - 1; i >= 0; i--) {
      if (!(handlers[i].listener instanceof GameplayListener)) {
        probe = i;
      }
      if (!handlers[i].ignoreCancelled) {
        receivesCancelled = i;
      }
      listeners[i] = handlers[i].listener;
      probes[i] = probe;
      cancelled[i] = receivesCancelled;
    }
    SlowPosts.Watch[] watches = new SlowPosts.Watch[PRIORITY_COUNT + 1];
    for (int i = 0; i < watches.length; i++) {
      watches[i] = slowPosts.new Watch();
    }
    return new Table(handlers, starts, mask, cancelledMask, Gates.of(eventClass, listeners, starts, cancelled), probes,
        cancelled, watches);
  }

  /** Tables of unrelated event types stay, so the players' routes through them do too. */
  private void dropTables(Class<?> type) {
    tables.keySet().removeIf(type::isAssignableFrom);
    addonTables.keySet().removeIf(type::isAssignableFrom);
  }

  private void removeFromType(Registration registration) {
    List<Registration> typed = byType.get(registration.type);
    if (typed != null) {
      typed.remove(registration);
      if (typed.isEmpty()) {
        byType.remove(registration.type);
      }
    }
  }

  private void unregister(Registration registration) {
    synchronized (lock) {
      if (!registration.active) {
        return;
      }
      registration.active = false;
      removeFromType(registration);
      List<Registration> owned = byOwner.get(registration.owner);
      if (owned != null) {
        owned.remove(registration);
        if (owned.isEmpty()) {
          byOwner.remove(registration.owner);
        }
      }
      dropTables(registration.type);
    }
    notifyRegistration(registration.type);
  }

  private record Table(Registration[] handlers, int[] starts, int priorityMask, int receivesCancelledMask,
                       @Nullable Gates gates, int[] probes, int[] cancelled, SlowPosts.Watch[] watches) {
    static final Table EMPTY = new Table(NO_HANDLERS, new int[PRIORITY_COUNT + 1], 0, 0, null, null, null,
        null);
  }

  private static final class Registration implements Subscription {
    private final AdaptEventBus bus;
    private final Object owner;
    private final Class<? extends AdaptEvent> type;
    private final EventPriority priority;
    private final boolean ignoreCancelled;
    private final EventListener<AdaptEvent> listener;
    private final @Nullable HandlerMethod method;
    private final long sequence;
    private volatile boolean active = true;

    private Registration(AdaptEventBus bus, Object owner, Class<? extends AdaptEvent> type, EventPriority priority,
                         boolean ignoreCancelled, EventListener<AdaptEvent> listener, @Nullable HandlerMethod method,
                         long sequence) {
      this.bus = bus;
      this.owner = owner;
      this.type = type;
      this.priority = priority;
      this.ignoreCancelled = ignoreCancelled;
      this.listener = listener;
      this.method = method;
      this.sequence = sequence;
    }

    @Override
    public Object owner() {
      return owner;
    }

    @Override
    public Class<? extends AdaptEvent> eventType() {
      return type;
    }

    @Override
    public EventPriority priority() {
      return priority;
    }

    @Override
    public boolean ignoreCancelled() {
      return ignoreCancelled;
    }

    @Override
    public boolean isActive() {
      return active;
    }

    @Override
    public void unregister() {
      bus.unregister(this);
    }
  }
}

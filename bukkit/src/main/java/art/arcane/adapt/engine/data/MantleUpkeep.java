package art.arcane.adapt.engine.data;

import art.arcane.adapt.Adapt;
import art.arcane.volmlib.util.mantle.MantleClosedException;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongPredicate;
import java.util.function.LongSupplier;

/**
 * Reads, saves and evicts a mantle's regions away from the game threads. One task per mantle runs at a time; it handles
 * a few regions and then queues again behind other work. A region that cannot be written stays loaded.
 */
final class MantleUpkeep {
  static final long IDLE_MILLIS = 60_000L;
  static final int REGIONS_PER_TASK = 8;
  static final int MAX_WAITING_LOADS = 256;
  // The mantle keeps every failed read until it closes, so reading ahead ends for a world after this many.
  static final int MAX_UNREADABLE = 16;

  private final AdaptMantle mantle;
  private final String worldName;
  private final Executor executor;
  private final LongSupplier clock;
  private final AtomicBoolean scheduled = new AtomicBoolean();
  private final AtomicBoolean saveRequested = new AtomicBoolean();
  private final AtomicReference<Set<Long>> evictionRequest = new AtomicReference<>();
  private final Set<Long> loads = ConcurrentHashMap.newKeySet();
  private volatile boolean stopped;
  // Everything below belongs to the one scheduled task.
  private final Deque<Long> saves = new ArrayDeque<>();
  private final Deque<Long> evictions = new ArrayDeque<>();
  private final Set<Long> busy = new HashSet<>();
  private final Set<Long> unreadable = new HashSet<>();
  private boolean loadedLast;
  private RuntimeException failure;
  private int failures;
  private int reportedFailures;

  MantleUpkeep(AdaptMantle mantle, String worldName, Executor executor, LongSupplier clock) {
    this.mantle = mantle;
    this.worldName = worldName;
    this.executor = executor;
    this.clock = clock;
  }

  /** Writes every region loaded when the task starts. They stay loaded. */
  void requestSave() {
    saveRequested.set(true);
    schedule();
  }

  /** Writes and unloads the regions nobody used for {@link #IDLE_MILLIS}, oldest first, except those in {@code keep}. */
  void requestEviction(Set<Long> keep) {
    evictionRequest.set(keep);
    schedule();
  }

  /**
   * Reads the regions that have a file and are not loaded, before a block event needs them. One left out because too
   * many wait is read by that event.
   */
  void requestLoads(Collection<Long> regions) {
    boolean added = false;
    for (Long region : regions) {
      if (!mantle.getLoadedRegions().containsKey(region) && loads.size() < MAX_WAITING_LOADS) {
        added |= loads.add(region);
      }
    }
    if (added) {
      schedule();
    }
  }

  /** Ends all work, for a mantle that is closed or handed on next. A region under way is finished. */
  void stop() {
    stopped = true;
  }

  private void schedule() {
    if (stopped || !scheduled.compareAndSet(false, true)) {
      return;
    }
    try {
      executor.execute(this::run);
    } catch (RejectedExecutionException stopped) {
      scheduled.set(false);
    }
  }

  private void run() {
    try {
      acceptRequests();
      int handled = 0;
      while (!stopped && handled < REGIONS_PER_TASK && handleNext()) {
        handled++;
      }
      if (saves.isEmpty() && evictions.isEmpty()) {
        reportFailures();
      }
    } catch (MantleClosedException closed) {
      loads.clear();
      saves.clear();
      evictions.clear();
    } finally {
      boolean unfinished = !saves.isEmpty() || !evictions.isEmpty();
      scheduled.set(false);
      // Requests are read after the flag clears: one made before that could not queue a task itself.
      if (unfinished || !loads.isEmpty() || saveRequested.get() || evictionRequest.get() != null) {
        schedule();
      }
    }
  }

  private void acceptRequests() {
    if (saveRequested.getAndSet(false)) {
      saves.clear();
      busy.clear();
      saves.addAll(mantle.getLoadedRegions().keySet());
    }
    Set<Long> keep = evictionRequest.getAndSet(null);
    if (keep != null) {
      evictions.clear();
      evictions.addAll(idleRegions(keep));
    }
  }

  // Loads take turns with evictions and saves, so a stream of arriving players never holds up a write.
  private boolean handleNext() {
    loadedLast = !loadedLast && loadNext();
    return loadedLast || writeNext() || loadNext();
  }

  private boolean loadNext() {
    Iterator<Long> waiting = loads.iterator();
    if (!waiting.hasNext()) {
      return false;
    }
    Long wanted = waiting.next();
    waiting.remove();
    load(wanted);
    return true;
  }

  // Evictions go first: they write the region too, and an unloaded region needs no save.
  private boolean writeNext() {
    Long idle = evictions.poll();
    if (idle != null) {
      if (isIdle(mantle.lastUsed(idle))) {
        attempt(idle, mantle::evict);
      }
      return true;
    }
    Long loaded = saves.poll();
    if (loaded == null) {
      return false;
    }
    if (!attempt(loaded, mantle::save) && busy.add(loaded)) {
      saves.add(loaded);
    }
    return true;
  }

  private void load(Long region) {
    if (unreadable.size() >= MAX_UNREADABLE || unreadable.contains(region)) {
      return;
    }
    try {
      mantle.load(region);
    } catch (MantleClosedException closed) {
      throw closed;
    } catch (RuntimeException reported) {
      // The mantle has logged it. From here on only a block event that needs the region tries again.
      unreadable.add(region);
    }
  }

  // False when the region was in use.
  private boolean attempt(long region, LongPredicate work) {
    try {
      return work.test(region);
    } catch (MantleClosedException closed) {
      throw closed;
    } catch (RuntimeException error) {
      failures++;
      if (failure == null) {
        failure = error;
      }
      return true;
    }
  }

  private List<Long> idleRegions(Set<Long> keep) {
    List<IdleRegion> idle = new ArrayList<>();
    for (Long region : mantle.getLoadedRegions().keySet()) {
      long lastUsed = mantle.lastUsed(region);
      if (isIdle(lastUsed) && !keep.contains(region)) {
        idle.add(new IdleRegion(region, lastUsed));
      }
    }
    idle.sort(Comparator.comparingLong(IdleRegion::lastUsed));
    return idle.stream().map(IdleRegion::region).toList();
  }

  private boolean isIdle(long lastUsed) {
    return lastUsed <= clock.getAsLong() - IDLE_MILLIS;
  }

  private void reportFailures() {
    if (failures > 0 && failures != reportedFailures) {
      Adapt.error("Could not write " + failures + " mantle region(s) of world " + worldName + "; they stay loaded and are tried again", failure);
    }
    reportedFailures = failures;
    failures = 0;
    failure = null;
  }

  private record IdleRegion(Long region, long lastUsed) {
  }
}

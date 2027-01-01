package art.arcane.adapt.engine.data;

import art.arcane.adapt.Adapt;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Mantles that could not be written when their world unloaded. Each stays open here, without its world, until a retry
 * writes it or the world loads again and takes it back.
 */
final class UnsavedMantles {
  private static final long RETRY_MILLIS = 60_000L;
  private static final Map<File, AdaptMantle> MANTLES = new ConcurrentHashMap<>();
  private static final AtomicLong NEXT_RETRY = new AtomicLong();

  private UnsavedMantles() {
  }

  static synchronized void keep(AdaptMantle mantle) {
    MANTLES.put(mantle.getDataFolder(), mantle);
  }

  /** The mantle kept for the folder, now owned by the caller, or null. Throws when it cannot serve the height and still cannot be written. */
  static synchronized AdaptMantle take(File dataFolder, int worldHeight) {
    AdaptMantle mantle = MANTLES.get(dataFolder);
    if (mantle == null) {
      return null;
    }
    if (mantle.getWorldHeight() != worldHeight) {
      mantle.close();
    }
    MANTLES.remove(dataFolder);
    return mantle.isClosed() ? null : mantle;
  }

  /** Starts a retry on the executor when something is kept and the last retry is long enough ago. */
  static void retry(Executor executor, long now) {
    long due = NEXT_RETRY.get();
    if (MANTLES.isEmpty() || now < due || !NEXT_RETRY.compareAndSet(due, now + RETRY_MILLIS)) {
      return;
    }
    executor.execute(UnsavedMantles::closeAll);
  }

  static synchronized void closeAll() {
    MANTLES.values().removeIf(UnsavedMantles::close);
  }

  /** The last attempt before the server stops. Names every folder that still misses changes. */
  static synchronized void stop() {
    closeAll();
    for (File folder : MANTLES.keySet()) {
      Adapt.error("The mantle data in " + folder + " could not be written before shutdown; changes since its last save are lost");
    }
  }

  private static boolean close(AdaptMantle mantle) {
    try {
      if (!mantle.isClosed()) {
        evictAll(mantle);
        mantle.close();
        Adapt.info("Saved the mantle data in " + mantle.getDataFolder() + " after an earlier failure");
      }
      return true;
    } catch (RuntimeException failure) {
      Adapt.debug("Mantle data in " + mantle.getDataFolder() + " still cannot be written: " + failure.getMessage());
      return false;
    }
  }

  // Region by region first: a failing Mantle.close() logs every region it could not write, on every retry. One that
  // fails does not keep the others from the disk.
  private static void evictAll(AdaptMantle mantle) {
    RuntimeException failure = null;
    for (Long region : List.copyOf(mantle.getLoadedRegions().keySet())) {
      try {
        mantle.evict(region);
      } catch (RuntimeException unwritten) {
        failure = unwritten;
      }
    }
    if (failure != null) {
      throw failure;
    }
  }
}

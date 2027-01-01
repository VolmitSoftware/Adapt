package art.arcane.adapt.api.internal;

import org.jetbrains.annotations.ApiStatus;

import java.util.concurrent.atomic.AtomicLong;

/** Counts changes to adaptations' items, including those that never raise a catalog revision. */
@ApiStatus.Internal
public final class ItemRegistrations {
  private static final AtomicLong REVISION = new AtomicLong();

  private ItemRegistrations() {
  }

  /** Rises on every change. Read it before the items: a change that lands in between then shows. */
  public static long revision() {
    return REVISION.get();
  }

  /** Call after an item joins an adaptation's list, and after a skill is put into the registry or taken out. */
  public static void changed() {
    REVISION.incrementAndGet();
  }
}

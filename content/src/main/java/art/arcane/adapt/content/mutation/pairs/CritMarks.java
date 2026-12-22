package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Hits an ability made critical. A mark changes no damage by itself: the ability applies its own multiplier and marks
 * the hit so crit readers see it. Bridges build a fresh event per priority with one dispatch id, and every priority of
 * a hit runs on one thread, so marks are kept per thread by dispatch id. Ids never repeat, so a mark cannot carry over
 * to a later hit; the last few are kept for hits dealt inside another hit's handlers.
 */
public final class CritMarks {
  private static final int KEPT = 16;
  private static final ThreadLocal<Deque<Long>> MARKS = ThreadLocal.withInitial(ArrayDeque::new);

  private CritMarks() {
  }

  public static void mark(EntityDamageByEntityEvent e) {
    Deque<Long> marks = MARKS.get();
    long id = e.dispatchId();
    if (marks.contains(id)) {
      return;
    }
    marks.addFirst(id);
    if (marks.size() > KEPT) {
      marks.removeLast();
    }
  }

  /** A vanilla critical hit or one an ability marked. */
  public static boolean isCritical(EntityDamageByEntityEvent e) {
    return e.isCritical() || MARKS.get().contains(e.dispatchId());
  }
}

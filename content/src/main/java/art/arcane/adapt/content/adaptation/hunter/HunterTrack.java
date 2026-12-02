package art.arcane.adapt.content.adaptation.hunter;

import java.util.ArrayDeque;
import java.util.Iterator;

/**
 * One hunter's progress along one wounded mob's trail. Reaching the trail's drops in the order they fell builds a
 * damage bonus; the bonus fades once the hunter stops making progress and is spent by the next hit.
 */
final class HunterTrack {
  static final int MAX_DROPS = 256;

  /**
   * {@code spacing}: mob travel between drops. {@code reach}: how close the hunter must pass to a drop.
   * {@code minMove}: hunter travel needed between credited drops. {@code lookAhead}: how many drops past the last one
   * reached still count as in order. {@code perDrop} and {@code max}: bonus per drop and its cap, as a fraction of
   * damage. {@code graceMillis}: time without progress before the bonus fades at {@code decayPerSecond}.
   */
  record Rules(double spacing, double reach, double minMove, int lookAhead, double perDrop, double max,
               long lifeMillis, long graceMillis, double decayPerSecond) {
  }

  private record Drop(long seq, double x, double y, double z, long at) {
  }

  private final ArrayDeque<Drop> drops = new ArrayDeque<>();
  private long nextSeq;
  private long cursor = -1L;
  private boolean anchored;
  private double anchorX;
  private double anchorY;
  private double anchorZ;
  private double bonus;
  private long lastProgressAt;
  private long decayedUntil;

  /** Records where the mob stood, once it has moved {@code spacing} from the last drop. True when a drop was added. */
  synchronized boolean drop(double x, double y, double z, long now, Rules rules) {
    prune(now, rules);
    Drop last = drops.peekLast();
    if (last != null && squared(last.x - x, last.y - y, last.z - z) < rules.spacing() * rules.spacing()) {
      return false;
    }
    drops.addLast(new Drop(nextSeq++, x, y, z, now));
    while (drops.size() > MAX_DROPS) {
      drops.pollFirst();
    }
    return true;
  }

  /**
   * Moves the hunter along the trail. The earliest unreached drop within reach is taken; it pays only when it lies
   * within {@code lookAhead} of the last drop reached and the hunter has moved since, otherwise it just picks the trail
   * up from there. True when the bonus grew.
   */
  synchronized boolean follow(double x, double y, double z, long now, Rules rules) {
    settle(now, rules);
    prune(now, rules);
    if (anchored && squared(anchorX - x, anchorY - y, anchorZ - z) < rules.minMove() * rules.minMove()) {
      return false;
    }
    double reachSquared = rules.reach() * rules.reach();
    for (Drop drop : drops) {
      if (drop.seq <= cursor || squared(drop.x - x, drop.y - y, drop.z - z) > reachSquared) {
        continue;
      }
      boolean inOrder = anchored && drop.seq - cursor <= Math.max(1, rules.lookAhead());
      cursor = drop.seq;
      anchored = true;
      anchorX = x;
      anchorY = y;
      anchorZ = z;
      if (!inOrder) {
        return false;
      }
      double before = bonus;
      bonus = Math.min(rules.max(), bonus + rules.perDrop());
      lastProgressAt = now;
      decayedUntil = now;
      return bonus > before;
    }
    return false;
  }

  /** The bonus right now, as a fraction of damage. */
  synchronized double bonus(long now, Rules rules) {
    settle(now, rules);
    return Math.max(0D, Math.min(rules.max(), bonus));
  }

  /** The bonus right now, which the landing hit spends. */
  synchronized double consume(long now, Rules rules) {
    double spent = bonus(now, rules);
    bonus = 0D;
    return spent;
  }

  /** Continues this track under a refreshed wound. */
  synchronized void inherit(HunterTrack from) {
    synchronized (from) {
      drops.clear();
      drops.addAll(from.drops);
      nextSeq = from.nextSeq;
      cursor = from.cursor;
      anchored = from.anchored;
      anchorX = from.anchorX;
      anchorY = from.anchorY;
      anchorZ = from.anchorZ;
      bonus = from.bonus;
      lastProgressAt = from.lastProgressAt;
      decayedUntil = from.decayedUntil;
    }
  }

  private void settle(long now, Rules rules) {
    long from = Math.max(lastProgressAt + rules.graceMillis(), decayedUntil);
    if (bonus > 0D && now > from) {
      bonus = Math.max(0D, bonus - rules.decayPerSecond() * (now - from) / 1000D);
    }
    decayedUntil = Math.max(decayedUntil, now);
  }

  private void prune(long now, Rules rules) {
    Iterator<Drop> iterator = drops.iterator();
    while (iterator.hasNext()) {
      if (now - iterator.next().at < rules.lifeMillis()) {
        return;
      }
      iterator.remove();
    }
  }

  private static double squared(double dx, double dy, double dz) {
    return dx * dx + dy * dy + dz * dz;
  }
}

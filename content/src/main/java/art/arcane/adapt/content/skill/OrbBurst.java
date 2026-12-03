package art.arcane.adapt.content.skill;

import java.util.ArrayDeque;
import java.util.Deque;

/** One player's vanilla XP paid as Discovery XP over a rolling window, so a large dump pays at most the cap. */
final class OrbBurst {
  private final Deque<Paid> paid = new ArrayDeque<>();
  private int total;

  /** The part of {@code amount} still payable in the window ending at {@code now}; a cap of 0 or less pays it all. */
  int take(int amount, long now, long windowMillis, int cap) {
    if (cap <= 0) {
      return amount;
    }
    while (!paid.isEmpty() && now - paid.peekFirst().at() >= windowMillis) {
      total -= paid.pollFirst().amount();
    }
    int payable = Math.max(0, Math.min(amount, cap - total));
    if (payable > 0) {
      paid.addLast(new Paid(now, payable));
      total += payable;
    }
    return payable;
  }

  private record Paid(long at, int amount) {
  }
}

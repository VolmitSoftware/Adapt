package art.arcane.adapt.content.adaptation.herbalism;

/**
 * A shared limit across the growth engines. Each busy queue asks once per server tick. Reserve
 * a share for each other queue seen on the previous busy tick, so even the last engine gets work under sustained
 * load. Unused early shares are available to later queues. No player or engine references survive.
 */
final class GrowthWorkBudget {
  private static final int ENGINES = 4;
  private final int limit;
  private long tick = Long.MIN_VALUE;
  private int remaining;
  private int previous;
  private int requests;

  GrowthWorkBudget(int limit) {
    this.limit = limit;
    remaining = limit;
  }

  synchronized int take(long now, int wanted) {
    if (wanted <= 0) {
      return 0;
    }
    if (now != tick) {
      previous = requests;
      remaining = limit;
      requests = 0;
      tick = now;
    }
    int share = remaining / Math.max(1, previous - requests);
    requests++;
    // Less frequent engines may always arrive after two busy ones. Keep at least one slot for each.
    int available = Math.max(0, remaining - Math.max(0, ENGINES - requests));
    int granted = Math.min(available, Math.min(wanted, share));
    remaining -= granted;
    return granted;
  }

  synchronized void refund(long now, int unused) {
    if (tick == now) {
      remaining += unused;
    }
  }
}

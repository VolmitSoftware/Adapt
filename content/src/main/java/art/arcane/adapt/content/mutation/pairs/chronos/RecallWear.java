package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** The durability each player's items lost in the last seconds, by item type and enchantments. */
final class RecallWear {
  private static final int MAX_ENTRIES = 64;
  private static final long KEEP_MILLIS = 12_000L;
  private final Map<UUID, Deque<Wear>> wear = new ConcurrentHashMap<>();

  private record Wear(long at, Id type, Map<Id, Integer> enchantments, int amount) {
  }

  void record(UUID player, ItemRef item, int amount, long now) {
    Deque<Wear> log = wear.computeIfAbsent(player, (UUID id) -> new ArrayDeque<>());
    synchronized (log) {
      log.addLast(new Wear(now, item.type(), Map.copyOf(item.enchantments()), amount));
      while (log.size() > MAX_ENTRIES || now - log.peekFirst().at() > KEEP_MILLIS) {
        log.removeFirst();
      }
    }
  }

  /** Removes and sums the wear an item like {@code item} took between {@code from} and {@code to}. */
  int take(UUID player, ItemRef item, boolean matchEnchantments, long from, long to) {
    Deque<Wear> log = wear.get(player);
    if (log == null) {
      return 0;
    }
    int total = 0;
    Map<Id, Integer> enchantments = matchEnchantments ? item.enchantments() : Map.of();
    synchronized (log) {
      Iterator<Wear> entries = log.iterator();
      while (entries.hasNext()) {
        Wear entry = entries.next();
        if (entry.at() >= from && entry.at() <= to && entry.type().equals(item.type())
            && (!matchEnchantments || entry.enchantments().equals(enchantments))) {
          total += entry.amount();
          entries.remove();
        }
      }
    }
    return total;
  }

  void forget(UUID player) {
    wear.remove(player);
  }
}

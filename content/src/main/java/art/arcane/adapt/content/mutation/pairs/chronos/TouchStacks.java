package art.arcane.adapt.content.mutation.pairs.chronos;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Aberrant Touch style stacks per attacker and target, fading when the hits stop. */
final class TouchStacks {
  private static final int MAX_TRACKED = 4096;
  private final Map<Key, Stack> stacks = new ConcurrentHashMap<>();

  /** Adds {@code count} stacks and returns the total, or 0 when the tracker is full. */
  int add(UUID attacker, UUID target, int count, long resetMillis) {
    long now = System.currentTimeMillis();
    if (stacks.size() >= MAX_TRACKED) {
      stacks.values().removeIf((Stack stack) -> now - stack.at() > resetMillis);
      if (stacks.size() >= MAX_TRACKED) {
        return 0;
      }
    }
    Stack next = stacks.merge(new Key(attacker, target), new Stack(count, now),
        (Stack old, Stack fresh) -> new Stack(now - old.at() > resetMillis ? count : old.count() + count, now));
    return next.count();
  }

  void clear(UUID attacker, UUID target) {
    stacks.remove(new Key(attacker, target));
  }

  void forget(UUID attacker) {
    stacks.keySet().removeIf((Key key) -> key.attacker().equals(attacker));
  }

  private record Key(UUID attacker, UUID target) {
  }

  private record Stack(int count, long at) {
  }
}

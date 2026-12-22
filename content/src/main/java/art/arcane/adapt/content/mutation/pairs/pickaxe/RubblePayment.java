package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pays a build batch from rock a bore cut and lifted out of the world first, then from {@code fallback}. What was lifted
 * and not used is handed back by {@link #leftover}, so nothing is both laid and dropped.
 */
final class RubblePayment implements BuildPayment {
  private final Map<Id, Integer> pool;
  private final Map<Id, ItemRef> samples;
  private final BuildPayment fallback;
  private final Map<ItemRef, Id> fromPool = new IdentityHashMap<>();

  RubblePayment(Map<Id, Integer> pool, Map<Id, ItemRef> samples, BuildPayment fallback) {
    this.pool = pool;
    this.samples = samples;
    this.fallback = fallback;
  }

  @Override
  public @Nullable ItemRef take(ItemRef unit) {
    Id type = unit.type();
    int left = pool.getOrDefault(type, 0);
    if (left > 0) {
      pool.put(type, left - 1);
      ItemRef one = unit.copyWithAmount(1);
      fromPool.put(one, type);
      return one;
    }
    return fallback.take(unit);
  }

  @Override
  public void giveBack(ItemRef taken) {
    Id type = fromPool.remove(taken);
    if (type != null) {
      pool.merge(type, 1, Integer::sum);
      return;
    }
    fallback.giveBack(taken);
  }

  /** The lifted rock no placement used, as stacks. */
  List<ItemRef> leftover() {
    List<ItemRef> stacks = new ArrayList<>();
    for (Map.Entry<Id, Integer> entry : pool.entrySet()) {
      ItemRef sample = samples.get(entry.getKey());
      int left = entry.getValue();
      while (left > 0 && sample != null) {
        int chunk = Math.min(left, Math.max(1, sample.maxStackSize()));
        stacks.add(sample.copyWithAmount(chunk));
        left -= chunk;
      }
    }
    return stacks;
  }
}

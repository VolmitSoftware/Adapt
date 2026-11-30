package art.arcane.adapt.platform.entity;

import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.List;
import java.util.function.Consumer;

/** A container's slots. Getters never return null; empty slots are an empty {@link ItemRef}. */
@ApiStatus.AvailableSince("1.0.0")
public interface InventoryRef {
  /** Number of slots. */
  int size();

  /** Largest stack one slot of this inventory holds, before the item's own stack limit applies. */
  int maxStackSize();

  /** Stack in the slot; see {@link ItemRef} for write-back rules. */
  ItemRef item(int slot);

  /** Puts {@code item} in the slot; null or empty clears it. */
  void setItem(int slot, ItemRef item);

  /** Adds items, merging stacks. Returns what did not fit (empty when everything fit). */
  List<ItemRef> addItem(ItemRef item);

  /**
   * Items of {@code item} that {@link #addItem} would leave over right now; 0 when all of it fits. Nothing changes.
   * Platforms judge this against the real container, so modded inventories of any size count in full.
   */
  default int remainingAfterAdd(ItemRef item) {
    if (item == null || item.isEmpty()) {
      return 0;
    }
    int limit = Math.min(item.maxStackSize(), maxStackSize());
    return new InventoryRoom().remaining(size(), item.amount(), (int slot, int amount) -> {
      ItemRef current = item(slot);
      if (current == null || current.isEmpty()) {
        return limit;
      }
      return current.isSimilar(item) ? limit - current.amount() : 0;
    });
  }

  /** Removes up to {@code amount} items of the type. Returns how many were removed. */
  int removeItem(Id type, int amount);

  /** True when the slots hold at least {@code amount} items of the type, counted across stacks. */
  boolean contains(Id type, int amount);

  /** True when the storage slots hold at least {@code amount} items similar to {@code item} (type and data, any count). */
  boolean containsAtLeast(ItemRef item, int amount);

  /** Removes up to {@code amount} items similar to {@code item} from the storage slots. Returns how many were removed. */
  int removeSimilar(ItemRef item, int amount);

  /** First slot holding the type, or -1. */
  int first(Id type);

  /**
   * Passes the type of each non-empty slot from {@code from} up to {@code to} (exclusive) to {@code action}, in slot
   * order, without copying stacks. A run of neighbouring slots holding one type may be passed once. Returns the slot
   * after the last one read: {@code to}, or {@link #size()} when the inventory ends first.
   */
  default int forEachType(int from, int to, Consumer<Id> action) {
    int end = Math.min(to, size());
    Id previous = null;
    for (int slot = Math.max(0, from); slot < end; slot++) {
      ItemRef stack = item(slot);
      if (stack == null || stack.isEmpty()) {
        continue;
      }
      Id type = stack.type();
      if (!type.equals(previous)) {
        action.accept(type);
        previous = type;
      }
    }
    return Math.max(from, end);
  }

  /** Copies of all slots, in slot order. */
  List<ItemRef> contents();

  /** Empties the slot. */
  void clear(int slot);
}

package art.arcane.adapt.platform.entity;

import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * Room for one stack across any number of slots. A scan starts at the slot that finished the previous fit and stops at
 * the first point the whole stack fits, so repeated checks for the same item stay cheap in very large inventories. An
 * item that found no room is remembered under the caller's key and stamp until either changes. Not thread-safe; keep
 * one per inventory on the thread that owns it.
 */
@ApiStatus.AvailableSince("1.0.0")
public final class InventoryRoom {
  private int hint;
  private Object fullKey;
  private long fullStamp;

  /** How many of {@code amount} items one slot takes; values above {@code amount} or below zero are clamped. */
  @FunctionalInterface
  public interface Slots {
    int accepts(int slot, int amount);
  }

  /** Items of {@code amount} that {@code slots} cannot take, scanning slots 0 to {@code count - 1}. */
  public int remaining(int count, int amount, Slots slots) {
    if (amount <= 0) {
      return 0;
    }
    if (count <= 0) {
      return amount;
    }
    int start = hint < count ? hint : 0;
    int remaining = amount;
    for (int offset = 0; offset < count; offset++) {
      int slot = start + offset;
      if (slot >= count) {
        slot -= count;
      }
      int taken = slots.accepts(slot, remaining);
      if (taken > 0) {
        remaining -= Math.min(remaining, taken);
        if (remaining == 0) {
          hint = slot;
          return 0;
        }
      }
    }
    return remaining;
  }

  /**
   * As {@link #remaining(int, int, Slots)}, but a stack under {@code key} that found no room at {@code stamp} is not
   * scanned again while the stamp holds. The stamp must change whenever the inventory may have gained room.
   */
  public int remaining(int count, int amount, Slots slots, Object key, long stamp) {
    if (amount > 0 && fullKey != null && fullStamp == stamp && fullKey.equals(key)) {
      return amount;
    }
    int remaining = remaining(count, amount, slots);
    if (remaining == amount && amount > 0 && key != null) {
      fullKey = key;
      fullStamp = stamp;
    } else if (Objects.equals(fullKey, key)) {
      fullKey = null;
    }
    return remaining;
  }
}

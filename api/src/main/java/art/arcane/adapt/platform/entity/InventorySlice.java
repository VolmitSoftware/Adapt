package art.arcane.adapt.platform.entity;

import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A run of neighbouring slots of another inventory, numbered from 0. Platforms use it to hand out part of a
 * container, such as the chest slots of a pack animal without its saddle and armor slots. Every change is written
 * back through the base inventory's slot setter.
 */
@ApiStatus.Internal
public final class InventorySlice implements InventoryRef {
  private final InventoryRef base;
  private final int from;
  private final int size;

  public InventorySlice(InventoryRef base, int from, int size) {
    this.base = Objects.requireNonNull(base, "base");
    if (from < 0 || size < 0 || from + size > base.size()) {
      throw new IllegalArgumentException("slots " + from + ".." + (from + size) + " outside " + base.size());
    }
    this.from = from;
    this.size = size;
  }

  @Override
  public int size() {
    return size;
  }

  @Override
  public int maxStackSize() {
    return base.maxStackSize();
  }

  @Override
  public ItemRef item(int slot) {
    return base.item(at(slot));
  }

  @Override
  public void setItem(int slot, ItemRef item) {
    base.setItem(at(slot), item);
  }

  @Override
  public List<ItemRef> addItem(ItemRef item) {
    if (item == null || item.isEmpty()) {
      return List.of();
    }
    int limit = Math.min(item.maxStackSize(), maxStackSize());
    int left = item.amount();
    for (int slot = 0; slot < size && left > 0; slot++) {
      ItemRef current = item(slot);
      if (!current.isEmpty() && current.isSimilar(item) && current.amount() < limit) {
        int moved = Math.min(left, limit - current.amount());
        setItem(slot, current.copyWithAmount(current.amount() + moved));
        left -= moved;
      }
    }
    for (int slot = 0; slot < size && left > 0; slot++) {
      if (item(slot).isEmpty()) {
        int moved = Math.min(left, limit);
        setItem(slot, item.copyWithAmount(moved));
        left -= moved;
      }
    }
    return left > 0 ? List.of(item.copyWithAmount(left)) : List.of();
  }

  @Override
  public int removeItem(Id type, int amount) {
    int left = amount;
    for (int slot = 0; slot < size && left > 0; slot++) {
      ItemRef current = item(slot);
      if (!current.isEmpty() && current.type().equals(type)) {
        left -= take(slot, current, left);
      }
    }
    return amount - left;
  }

  @Override
  public boolean contains(Id type, int amount) {
    int total = 0;
    for (int slot = 0; slot < size; slot++) {
      ItemRef current = item(slot);
      if (!current.isEmpty() && current.type().equals(type)) {
        total += current.amount();
      }
    }
    return total >= amount;
  }

  @Override
  public boolean containsAtLeast(ItemRef item, int amount) {
    int total = 0;
    for (int slot = 0; slot < size; slot++) {
      ItemRef current = item(slot);
      if (!current.isEmpty() && current.isSimilar(item)) {
        total += current.amount();
      }
    }
    return total >= amount;
  }

  @Override
  public int removeSimilar(ItemRef item, int amount) {
    int left = amount;
    for (int slot = 0; slot < size && left > 0; slot++) {
      ItemRef current = item(slot);
      if (!current.isEmpty() && current.isSimilar(item)) {
        left -= take(slot, current, left);
      }
    }
    return amount - left;
  }

  @Override
  public int first(Id type) {
    for (int slot = 0; slot < size; slot++) {
      ItemRef current = item(slot);
      if (!current.isEmpty() && current.type().equals(type)) {
        return slot;
      }
    }
    return -1;
  }

  @Override
  public List<ItemRef> contents() {
    List<ItemRef> copies = new ArrayList<>(size);
    for (int slot = 0; slot < size; slot++) {
      copies.add(item(slot).copy());
    }
    return copies;
  }

  @Override
  public void clear(int slot) {
    base.clear(at(slot));
  }

  private int take(int slot, ItemRef current, int wanted) {
    int taken = Math.min(wanted, current.amount());
    int rest = current.amount() - taken;
    if (rest <= 0) {
      clear(slot);
    } else {
      setItem(slot, current.copyWithAmount(rest));
    }
    return taken;
  }

  private int at(int slot) {
    if (slot < 0 || slot >= size) {
      throw new IndexOutOfBoundsException("slot " + slot + " outside " + size);
    }
    return from + slot;
  }
}

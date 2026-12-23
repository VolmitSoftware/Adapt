package art.arcane.adapt.testkit;

import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.InventoryRoom;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/**
 * Player inventory with vanilla slot numbering: 0-35 storage (0-8 hotbar), 36-39 armour (feet to head), 40 off hand.
 * A modded inventory adds storage slots from 41 on, as inventory mods that append to the player container do. Slot
 * reads return the live stack, like Bukkit mirrors; {@link #contents()} returns copies, as every platform does.
 */
public final class FakeInventory implements PlayerInventoryRef {
  private static final int STORAGE = 36;
  private static final int EQUIPMENT = 5;
  private static final int OFF_HAND = 40;
  private final ItemRef[] slots;
  private final InventoryRoom room = new InventoryRoom();
  private int heldSlot;
  private ItemRef cursor = FakeItem.empty();
  private boolean copyingWrites;
  private boolean mirroringReads;

  public FakeInventory() {
    this(0);
  }

  /** A modded inventory with {@code extraStorage} storage slots after the off hand. */
  public FakeInventory(int extraStorage) {
    slots = new ItemRef[STORAGE + EQUIPMENT + extraStorage];
  }

  /** Storage slots in fill order, the vanilla 36 first. */
  public int storageSlots() {
    return slots.length - EQUIPMENT;
  }

  /** Inventory slot of the {@code index}th storage slot. */
  public int storageSlot(int index) {
    return index < STORAGE ? index : index + EQUIPMENT;
  }

  @Override
  public int size() {
    return slots.length;
  }

  @Override
  public int maxStackSize() {
    return 99;
  }

  @Override
  public ItemRef item(int slot) {
    ItemRef item = slots[slot];
    return item == null ? FakeItem.empty() : mirroringReads ? mirror(item) : item;
  }

  /** Hands out a new reference to the stored stack on every slot read, as Bukkit does. */
  public FakeInventory mirroringReads() {
    mirroringReads = true;
    return this;
  }

  private static ItemRef mirror(ItemRef stored) {
    return (ItemRef) Proxy.newProxyInstance(ItemRef.class.getClassLoader(), new Class<?>[]{ItemRef.class},
        (Object view, Method method, Object[] arguments) -> method.invoke(stored, arguments));
  }

  /** Stores a copy on every slot write, as Bukkit and vanilla inventories do, so a written stack is a new instance. */
  public FakeInventory copyingWrites() {
    copyingWrites = true;
    return this;
  }

  @Override
  public void setItem(int slot, ItemRef item) {
    slots[slot] = item == null || item.isEmpty() ? null : copyingWrites ? item.copy() : item;
  }

  @Override
  public List<ItemRef> addItem(ItemRef item) {
    ItemRef remaining = item.copy();
    int storage = storageSlots();
    for (int index = 0; index < storage && remaining.amount() > 0; index++) {
      ItemRef current = slots[storageSlot(index)];
      if (current != null && current.isSimilar(remaining) && current.amount() < current.maxStackSize()) {
        int moved = Math.min(remaining.amount(), current.maxStackSize() - current.amount());
        current.setAmount(current.amount() + moved);
        remaining.setAmount(remaining.amount() - moved);
      }
    }
    for (int index = 0; index < storage && remaining.amount() > 0; index++) {
      int slot = storageSlot(index);
      if (slots[slot] == null) {
        int moved = Math.min(remaining.amount(), remaining.maxStackSize());
        slots[slot] = remaining.copyWithAmount(moved);
        remaining.setAmount(remaining.amount() - moved);
      }
    }
    return remaining.amount() > 0 ? List.of(remaining) : List.of();
  }

  @Override
  public int remainingAfterAdd(ItemRef item) {
    if (item == null || item.isEmpty()) {
      return 0;
    }
    int limit = item.maxStackSize();
    return room.remaining(storageSlots(), item.amount(), (int index, int amount) -> {
      ItemRef current = slots[storageSlot(index)];
      if (current == null) {
        return limit;
      }
      return current.isSimilar(item) ? limit - current.amount() : 0;
    });
  }

  @Override
  public int removeItem(Id type, int amount) {
    int left = amount;
    for (int index = 0; index < storageSlots() && left > 0; index++) {
      int slot = storageSlot(index);
      ItemRef current = slots[slot];
      if (current != null && current.type().equals(type)) {
        int taken = Math.min(left, current.amount());
        current.setAmount(current.amount() - taken);
        left -= taken;
        if (current.amount() <= 0) {
          slots[slot] = null;
        }
      }
    }
    return amount - left;
  }

  @Override
  public boolean containsAtLeast(ItemRef item, int amount) {
    if (item == null || item.isEmpty()) {
      return false;
    }
    int found = 0;
    for (int index = 0; index < storageSlots(); index++) {
      ItemRef current = slots[storageSlot(index)];
      if (current != null && current.isSimilar(item)) {
        found += current.amount();
      }
    }
    return found >= amount;
  }

  @Override
  public int removeSimilar(ItemRef item, int amount) {
    int left = amount;
    for (int index = 0; index < storageSlots() && left > 0; index++) {
      int slot = storageSlot(index);
      ItemRef current = slots[slot];
      if (current != null && item != null && current.isSimilar(item)) {
        int taken = Math.min(left, current.amount());
        current.setAmount(current.amount() - taken);
        left -= taken;
        if (current.amount() <= 0) {
          slots[slot] = null;
        }
      }
    }
    return amount - left;
  }

  @Override
  public boolean contains(Id type, int amount) {
    int found = 0;
    for (int index = 0; index < storageSlots(); index++) {
      ItemRef current = slots[storageSlot(index)];
      if (current != null && current.type().equals(type)) {
        found += current.amount();
      }
    }
    return found >= amount;
  }

  @Override
  public int first(Id type) {
    for (int index = 0; index < storageSlots(); index++) {
      int slot = storageSlot(index);
      if (slots[slot] != null && slots[slot].type().equals(type)) {
        return slot;
      }
    }
    return -1;
  }

  @Override
  public List<ItemRef> contents() {
    List<ItemRef> copies = new ArrayList<>(slots.length);
    for (ItemRef item : slots) {
      copies.add(item == null ? FakeItem.empty() : item.copy());
    }
    return copies;
  }

  @Override
  public void clear(int slot) {
    slots[slot] = null;
  }

  @Override
  public ItemRef mainHand() {
    return item(heldSlot);
  }

  @Override
  public void setMainHand(ItemRef item) {
    setItem(heldSlot, item);
  }

  @Override
  public ItemRef offHand() {
    return item(OFF_HAND);
  }

  @Override
  public void setOffHand(ItemRef item) {
    setItem(OFF_HAND, item);
  }

  @Override
  public ItemRef armor(EquipmentSlot slot) {
    return item(armorSlot(slot));
  }

  @Override
  public void setArmor(EquipmentSlot slot, ItemRef item) {
    setItem(armorSlot(slot), item);
  }

  @Override
  public int heldSlot() {
    return heldSlot;
  }

  @Override
  public void setHeldSlot(int slot) {
    heldSlot = slot;
  }

  @Override
  public ItemRef cursor() {
    return cursor;
  }

  @Override
  public void setCursor(ItemRef item) {
    cursor = item == null ? FakeItem.empty() : item;
  }

  private static int armorSlot(EquipmentSlot slot) {
    return switch (slot) {
      case FEET -> 36;
      case LEGS -> 37;
      case CHEST -> 38;
      case HEAD -> 39;
      default -> throw new IllegalArgumentException("Not an armour slot: " + slot);
    };
  }
}

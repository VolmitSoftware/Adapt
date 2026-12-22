package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * What a player carries for an ability to draw on: the inventory's storage slots first, then the closed Backpacks in
 * the inventory and the chest slot. An open Backpack is skipped, its stored data being stale until it closes.
 */
public final class CarriedSupply {
  static final int STORAGE_SLOTS = 36;
  static final int CHEST_SLOT = 38;

  private CarriedSupply() {
  }

  /** Removes up to {@code amount} items {@code match} accepts, inventory first, and returns how many were taken. */
  public static int take(PlayerRef player, Predicate<ItemRef> match, int amount) {
    if (amount <= 0) {
      return 0;
    }
    PlayerInventoryRef inventory = player.inventory();
    int taken = 0;
    for (int slot = 0; slot < STORAGE_SLOTS && taken < amount; slot++) {
      ItemRef stack = inventory.item(slot);
      if (stack == null || stack.isEmpty() || BackpackItem.isBackpack(stack) || !match.test(stack)) {
        continue;
      }
      int used = Math.min(amount - taken, stack.amount());
      if (used == stack.amount()) {
        inventory.clear(slot);
      } else {
        inventory.setItem(slot, stack.copyWithAmount(stack.amount() - used));
      }
      taken += used;
    }
    return taken + fromPacks(player, match, amount - taken, null);
  }

  /** A copy of the first stack {@code match} accepts, inventory first; nothing is taken. Null when none is carried. */
  public static @Nullable ItemRef find(PlayerRef player, Predicate<ItemRef> match) {
    PlayerInventoryRef inventory = player.inventory();
    for (int slot = 0; slot < STORAGE_SLOTS; slot++) {
      ItemRef stack = inventory.item(slot);
      if (stack != null && !stack.isEmpty() && !BackpackItem.isBackpack(stack) && match.test(stack)) {
        return stack.copy();
      }
    }
    for (Pack pack : packs(player)) {
      for (ItemRef stack : pack.read()) {
        if (stack != null && !stack.isEmpty() && match.test(stack)) {
          return stack.copy();
        }
      }
    }
    return null;
  }

  /**
   * Removes up to {@code amount} items {@code match} accepts from the carried Backpacks, saving each pack once, and
   * returns how many were taken; each taken stack is added to {@code taken} when given.
   */
  static int fromPacks(PlayerRef player, Predicate<ItemRef> match, int amount, @Nullable List<ItemRef> taken) {
    int removed = 0;
    for (Pack pack : packs(player)) {
      if (removed >= amount) {
        break;
      }
      ItemRef[] contents = pack.read();
      boolean changed = false;
      for (int index = 0; index < contents.length && removed < amount; index++) {
        ItemRef stack = contents[index];
        if (stack == null || stack.isEmpty() || !match.test(stack)) {
          continue;
        }
        int used = Math.min(amount - removed, stack.amount());
        contents[index] = used == stack.amount() ? null : stack.copyWithAmount(stack.amount() - used);
        if (taken != null) {
          taken.add(stack.copyWithAmount(used));
        }
        removed += used;
        changed = true;
      }
      if (changed) {
        pack.write(contents);
      }
    }
    return removed;
  }

  /** Live views of the closed Backpacks the player carries, storage slots first and the chest slot last. */
  static List<Pack> packs(PlayerRef player) {
    PlayerInventoryRef inventory = player.inventory();
    List<Pack> packs = new ArrayList<>();
    for (int slot = 0; slot <= CHEST_SLOT; slot++) {
      if (slot >= STORAGE_SLOTS && slot != CHEST_SLOT) {
        continue;
      }
      ItemRef item = inventory.item(slot);
      String id = BackpackItem.isBackpack(item) ? BackpackItem.identityOf(item) : null;
      if (id != null && !CraftingBackpacks.isOpen(item)) {
        packs.add(new Pack(inventory, slot, id));
      }
    }
    return packs;
  }

  /**
   * One carried Backpack's stored stacks. Every read and write goes to the pack itself; once the pack leaves its slot
   * the view reads empty. Writes may only take: a slot can be cleared or lowered, never filled.
   */
  static final class Pack implements InventoryRef {
    private final PlayerInventoryRef inventory;
    private final int slot;
    private final String id;

    Pack(PlayerInventoryRef inventory, int slot, String id) {
      this.inventory = inventory;
      this.slot = slot;
      this.id = id;
    }

    private @Nullable ItemRef pack() {
      ItemRef item = inventory.item(slot);
      return BackpackItem.isBackpack(item) && id.equals(BackpackItem.identityOf(item)) && !CraftingBackpacks.isOpen(item)
          ? item : null;
    }

    ItemRef[] read() {
      ItemRef pack = pack();
      if (pack == null) {
        return new ItemRef[0];
      }
      try {
        return BackpackItem.readContents(pack);
      } catch (IllegalStateException unreadable) {
        return new ItemRef[0];
      }
    }

    void write(ItemRef[] contents) {
      ItemRef pack = pack();
      if (pack != null) {
        CraftingBulkArtisan.writePack(pack, contents);
      }
    }

    @Override
    public int size() {
      return read().length;
    }

    @Override
    public int maxStackSize() {
      return 64;
    }

    @Override
    public ItemRef item(int index) {
      ItemRef[] contents = read();
      ItemRef stack = index >= 0 && index < contents.length ? contents[index] : null;
      return stack == null ? empty() : stack;
    }

    @Override
    public void setItem(int index, ItemRef item) {
      ItemRef[] contents = read();
      ItemRef current = index >= 0 && index < contents.length ? contents[index] : null;
      if (current == null) {
        return;
      }
      if (item == null || item.isEmpty()) {
        contents[index] = null;
      } else if (item.isSimilar(current) && item.amount() <= current.amount()) {
        contents[index] = item.copy();
      } else {
        return;
      }
      write(contents);
    }

    @Override
    public List<ItemRef> addItem(ItemRef item) {
      return item == null || item.isEmpty() ? List.of() : List.of(item);
    }

    @Override
    public int remainingAfterAdd(ItemRef item) {
      return item == null || item.isEmpty() ? 0 : item.amount();
    }

    @Override
    public int removeItem(Id type, int amount) {
      return remove((ItemRef stack) -> stack.type().equals(type), amount);
    }

    @Override
    public boolean contains(Id type, int amount) {
      return count((ItemRef stack) -> stack.type().equals(type)) >= amount;
    }

    @Override
    public boolean containsAtLeast(ItemRef item, int amount) {
      return count(item::isSimilar) >= amount;
    }

    @Override
    public int removeSimilar(ItemRef item, int amount) {
      return remove(item::isSimilar, amount);
    }

    @Override
    public int first(Id type) {
      ItemRef[] contents = read();
      for (int index = 0; index < contents.length; index++) {
        if (contents[index] != null && contents[index].type().equals(type)) {
          return index;
        }
      }
      return -1;
    }

    @Override
    public List<ItemRef> contents() {
      ItemRef[] contents = read();
      List<ItemRef> copies = new ArrayList<>(contents.length);
      for (ItemRef stack : contents) {
        copies.add(stack == null ? empty() : stack.copy());
      }
      return copies;
    }

    @Override
    public void clear(int index) {
      setItem(index, null);
    }

    private int count(Predicate<ItemRef> match) {
      int total = 0;
      for (ItemRef stack : read()) {
        if (stack != null && match.test(stack)) {
          total += stack.amount();
        }
      }
      return total;
    }

    private int remove(Predicate<ItemRef> match, int amount) {
      ItemRef[] contents = read();
      int removed = 0;
      for (int index = 0; index < contents.length && removed < amount; index++) {
        ItemRef stack = contents[index];
        if (stack == null || !match.test(stack)) {
          continue;
        }
        int used = Math.min(amount - removed, stack.amount());
        contents[index] = used == stack.amount() ? null : stack.copyWithAmount(stack.amount() - used);
        removed += used;
      }
      if (removed > 0) {
        write(contents);
      }
      return removed;
    }

    private static ItemRef empty() {
      return AdaptApi.platform().host().items().empty();
    }
  }
}

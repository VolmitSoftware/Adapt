package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;

/**
 * A live, take-only view of one player's Spoil Satchel as stacks of up to 64, for recipe-book crafting. Reads come from
 * the store each time; a write can only lower a stack or clear it, never fill one, so nothing enters the satchel
 * through it.
 */
final class SatchelView implements InventoryRef {
  private static final int STACK = 64;
  private final PlayerRef player;

  SatchelView(PlayerRef player) {
    this.player = player;
  }

  private List<ItemRef> stacks() {
    List<ItemRef> stacks = new ArrayList<>();
    int[] counts = SpoilStore.counts(player);
    for (int slot = 0; slot < counts.length; slot++) {
      int left = counts[slot];
      while (left > 0) {
        int size = Math.min(STACK, left);
        stacks.add(AdaptApi.platform().host().items().create(SpoilStore.TYPES.get(slot), size));
        left -= size;
      }
    }
    return stacks;
  }

  private static ItemRef empty() {
    return AdaptApi.platform().host().items().empty();
  }

  @Override
  public int size() {
    return stacks().size();
  }

  @Override
  public int maxStackSize() {
    return STACK;
  }

  @Override
  public ItemRef item(int slot) {
    List<ItemRef> stacks = stacks();
    return slot >= 0 && slot < stacks.size() ? stacks.get(slot) : empty();
  }

  @Override
  public void setItem(int slot, ItemRef item) {
    ItemRef current = item(slot);
    if (current.isEmpty()) {
      return;
    }
    if (item == null || item.isEmpty()) {
      SpoilStore.withdraw(player, current.type(), current.amount());
    } else if (item.isSimilar(current) && item.amount() < current.amount()) {
      SpoilStore.withdraw(player, current.type(), current.amount() - item.amount());
    }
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
    return SpoilStore.withdraw(player, type, amount);
  }

  @Override
  public boolean contains(Id type, int amount) {
    return SpoilStore.count(player, type) >= amount;
  }

  @Override
  public boolean containsAtLeast(ItemRef item, int amount) {
    return item != null && !item.isEmpty() && contains(item.type(), amount);
  }

  @Override
  public int removeSimilar(ItemRef item, int amount) {
    return item == null || item.isEmpty() ? 0 : SpoilStore.withdraw(player, item.type(), amount);
  }

  @Override
  public int first(Id type) {
    List<ItemRef> stacks = stacks();
    for (int index = 0; index < stacks.size(); index++) {
      if (stacks.get(index).type().equals(type)) {
        return index;
      }
    }
    return -1;
  }

  @Override
  public List<ItemRef> contents() {
    return stacks();
  }

  @Override
  public void clear(int slot) {
    setItem(slot, null);
  }
}

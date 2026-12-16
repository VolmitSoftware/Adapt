package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.ItemCraftedEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * One click, including all the batches a shift-click actually makes. Extra items and ingredient refunds wait
 * until the result has been taken. Abilities share a budget of one ingredient per occupied recipe cell.
 */
public final class CraftReceipt {
  private final CraftItemEvent click;
  private final Id result;
  private final List<Consumer<CraftReceipt>> rewards = new ArrayList<>();
  private final List<Runnable> rollbacks = new ArrayList<>();
  private final Map<Id, Integer> remaining = new HashMap<>();
  private boolean settled;
  private int made;
  private ItemCraftedEvent report;

  public CraftReceipt(CraftItemEvent click) {
    this.click = click;
    result = click.currentItem().type();
    for (ItemRef item : click.matrix()) {
      if (item != null && !item.isEmpty() && !item.type().equals(result)
          && !CraftingIngredients.leavesContainer(item.type())) {
        remaining.merge(item.type(), 1, Integer::sum);
      }
    }
  }

  public CraftItemEvent click() {
    return click;
  }

  public Id result() {
    return result;
  }

  public Set<Id> ingredients() {
    return Set.copyOf(remaining.keySet());
  }

  public int made() {
    return made;
  }

  public boolean available(Id type) {
    return remaining.getOrDefault(type, 0) > 0;
  }

  public boolean claim(Id type) {
    if (!available(type)) {
      return false;
    }
    remaining.merge(type, -1, Integer::sum);
    return true;
  }

  public void after(Consumer<CraftReceipt> reward) {
    rewards.add(reward);
  }

  /** Only costs taken outside the crafting grid need to be restored. */
  public void onFailure(Runnable rollback) {
    rollbacks.add(rollback);
  }

  public void accept(ItemCraftedEvent event) {
    ItemRef item = event.crafted();
    if (item.isEmpty() || item.amount() <= 0 || !result.equals(item.type())
        || (event.recipeKey() != null && click.recipeKey() != null && !event.recipeKey().equals(click.recipeKey()))) {
      return;
    }
    report = event;
    made = (int) Math.min(Integer.MAX_VALUE, (long) made + item.amount());
  }

  public void settle() {
    if (settled) {
      return;
    }
    settled = true;
    if (click.dispatchCancelled() || report == null || !report.confirmed()) {
      rollbacks.forEach(Runnable::run);
    } else {
      rewards.forEach(reward -> reward.accept(this));
    }
    rollbacks.clear();
    rewards.clear();
  }
}

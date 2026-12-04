package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;

/**
 * Stacks lent from a store into a player's free inventory slots while a crafting grid is open, and handed back to the
 * store when it closes: what the grid used up stays spent, the rest goes home.
 */
public final class Loans {
  private static final int STORAGE_SLOTS = 36;
  private final Map<UUID, List<Loan>> open = new ConcurrentHashMap<>();

  /** Lends up to {@code most} stacks from {@code sources}, one free inventory slot each; the stacks lent. */
  public int lend(PlayerRef player, List<InventoryRef> sources, int slotsPerSource, int most) {
    settle(player);
    List<Loan> loans = new ArrayList<>();
    InventoryRef inventory = player.inventory();
    for (InventoryRef source : sources) {
      for (int slot = 0; slot < Math.min(slotsPerSource, source.size()) && loans.size() < most; slot++) {
        ItemRef stack = source.item(slot);
        int free = freeSlot(inventory);
        if (stack == null || stack.isEmpty() || free < 0) {
          continue;
        }
        inventory.setItem(free, stack.copy());
        FidelityKit.fly(stack, Refunds.bench(player), player);
        source.setItem(slot, AdaptApi.platform().host().items().empty());
        loans.add(new Loan(source, slot, stack.copy()));
      }
    }
    if (!loans.isEmpty()) {
      open.put(player.uuid(), loans);
    }
    return loans.size();
  }

  /** Hands back what is left of every open loan of the player. */
  public void settle(PlayerRef player) {
    List<Loan> loans = open.remove(player.uuid());
    if (loans == null) {
      return;
    }
    InventoryRef inventory = player.inventory();
    for (Loan loan : loans) {
      int back = inventory.removeSimilar(loan.stack(), loan.stack().amount());
      if (back <= 0) {
        continue;
      }
      FidelityKit.fly(loan.stack().copyWithAmount(back), player.location().add(0D, 1D, 0D), Refunds.bench(player));
      ItemRef home = loan.source().item(loan.slot());
      if (home == null || home.isEmpty()) {
        loan.source().setItem(loan.slot(), loan.stack().copyWithAmount(back));
      } else {
        for (ItemRef spill : loan.source().addItem(loan.stack().copyWithAmount(back))) {
          Refunds.give(player, spill);
        }
      }
    }
  }

  /**
   * Drops the player's open loans without handing anything back. Called on death: by the time the death closes the
   * table the lent stacks are already dropped, or kept with the inventory, like any other stack the player carried.
   */
  public void forget(PlayerRef player) {
    open.remove(player.uuid());
  }

  public void clear() {
    open.clear();
  }

  private static int freeSlot(InventoryRef inventory) {
    for (int slot = 0; slot < STORAGE_SLOTS; slot++) {
      ItemRef item = inventory.item(slot);
      if (item == null || item.isEmpty()) {
        return slot;
      }
    }
    return -1;
  }

  private record Loan(InventoryRef source, int slot, ItemRef stack) {
  }
}

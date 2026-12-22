package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;

import java.util.function.IntUnaryOperator;

/**
 * Tops up the main hand one tick after a placement, as Supply Line refills it. A change to the hand stack inside the
 * place event lands twice on Bukkit (the event item and the hand are separate views of one stack) and stops the server
 * from taking the placed block.
 */
final class HandTopUp {
  private HandTopUp() {
  }

  /**
   * Next tick, asks {@code supply} for at most the room the held stack like {@code template} has left and adds what it
   * returns. With anything else in the hand, {@code supply} gets no room and must keep its items.
   */
  static void later(PlayerRef player, ItemRef template, IntUnaryOperator supply) {
    AdaptApi.scheduler().runEntity(player, () -> {
      ItemRef held = player.inventory().mainHand();
      boolean empty = held == null || held.isEmpty();
      int room = !player.isOnline() || (!empty && !held.isSimilar(template)) ? 0
          : template.maxStackSize() - (empty ? 0 : held.amount());
      int added = supply.applyAsInt(Math.max(0, room));
      if (added > 0) {
        player.inventory().setMainHand(template.copyWithAmount((empty ? 0 : held.amount()) + added));
      }
    }, 1);
  }

  /** Whether the store holds any stack like {@code like}. */
  static boolean stored(InventoryRef store, ItemRef like) {
    for (int slot = 0; slot < store.size(); slot++) {
      ItemRef stored = store.item(slot);
      if (stored != null && !stored.isEmpty() && stored.isSimilar(like)) {
        return true;
      }
    }
    return false;
  }

  /** Takes up to {@code most} items like {@code like} out of the store; how many it took. */
  static int pull(InventoryRef store, ItemRef like, int most) {
    int taken = 0;
    for (int slot = 0; slot < store.size() && taken < most; slot++) {
      ItemRef stored = store.item(slot);
      if (stored == null || stored.isEmpty() || !stored.isSimilar(like)) {
        continue;
      }
      int take = Math.min(most - taken, stored.amount());
      stored.setAmount(stored.amount() - take);
      store.setItem(slot, stored.amount() <= 0 ? null : stored);
      taken += take;
    }
    return taken;
  }
}

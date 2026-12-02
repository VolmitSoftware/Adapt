package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingBooks;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.EnchantOffer;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting table offers an ability rewrote: the offer shown is only a hint, so the pick is remembered per button
 * and written into the enchantments the table adds when that button is taken.
 */
final class OfferPicks {
  private final Map<UUID, Map<Integer, Pick>> picks = new ConcurrentHashMap<>();
  private final Set<UUID> committed = ConcurrentHashMap.newKeySet();

  private record Pick(Id enchantment, int level) {
  }

  /** Shows {@code enchantment} at {@code level} on offer {@code button} and remembers it for the commit. */
  void pick(PlayerRef player, int button, EnchantOffer offer, Id enchantment, int level) {
    offer.setEnchantment(enchantment);
    offer.setLevel(level);
    picks.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>()).put(button, new Pick(enchantment, level));
  }

  /** Forgets earlier picks before a table rolls new offers. */
  void clear(PlayerRef player) {
    picks.remove(player.uuid());
    committed.remove(player.uuid());
  }

  /**
   * Writes the offers into the open table where offers are real, so the button grants the shown pick by itself and
   * nothing is rewritten on take.
   */
  void commit(PrepareItemEnchantEvent e) {
    if (EnchantingCues.commit(e.player(), e.offers())) {
      committed.add(e.player().uuid());
    }
  }

  /** As {@link #commit(PrepareItemEnchantEvent)}, with {@code icon} drawn beside each picked row's clue. */
  void commit(PrepareItemEnchantEvent e, Id icon) {
    Map<Integer, Pick> shown = picks.get(e.player().uuid());
    Set<Integer> marked = shown == null ? Set.of() : Set.copyOf(shown.keySet());
    if (EnchantingCues.commit(e.player(), e.offers(), icon, marked)) {
      committed.add(e.player().uuid());
    }
  }

  /** Adds the remembered pick for the taken button, dropping enchantments it conflicts with; true when it did. */
  boolean apply(EnchantItemEvent e) {
    Map<Integer, Pick> shown = picks.remove(e.player().uuid());
    if (committed.remove(e.player().uuid())) {
      return false;
    }
    Pick pick = shown == null ? null : shown.get(e.button());
    if (pick == null || !AdaptApi.platform().host().items().canEnchant(pick.enchantment(), e.item())) {
      return false;
    }
    Map<Id, Integer> adds = e.enchantsToAdd();
    for (Id present : new ArrayList<>(adds.keySet())) {
      if (EnchantingBooks.conflictsWithAny(List.of(present), pick.enchantment())) {
        adds.remove(present);
      }
    }
    adds.put(pick.enchantment(), pick.level());
    return true;
  }

  void forget(UUID player) {
    picks.remove(player);
    committed.remove(player);
  }
}

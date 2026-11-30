package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingBooks;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingEchoes;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingGrindstones;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingRerolls;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowmeld;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

/** What several Enchanting abilities share: charging a held book as Echo of Knowledge does, and paying for a reroll. */
final class EnchantingPairKit {
  /** Echo of Knowledge's default charge for one enchantment level. */
  static final int ECHO_THRESHOLD = 120;
  private static final Id INVISIBILITY = Id.minecraft("invisibility");

  private EnchantingPairKit() {
  }

  /**
   * Whether Shadowmeld hides the player. With Stealth mutated Shadowmeld only runs fused into Umbral Form, whose veil
   * (sneaking and invisible while Umbral Form is learned) never enters Shadowmeld's own meld set.
   */
  static boolean melded(PlayerRef player) {
    if (StealthShadowmeld.isMelded(player)) {
      return true;
    }
    UmbralForm umbral = PairAbility.owned(UmbralForm.ID, UmbralForm.class);
    return umbral != null && umbral.isEnabled() && player.isSneaking() && player.hasEffect(INVISIBILITY)
        && umbral.getActiveLevel(player) > 0;
  }

  /** An enchanted book holding at least one stored enchantment. */
  static boolean isChargeableBook(@Nullable ItemRef item) {
    return ItemKinds.isItem(item) && EnchantingBooks.ENCHANTED_BOOK.equals(item.type()) && !item.storedEnchantments().isEmpty();
  }

  /** The hand holding a chargeable book, main hand first, among the hands allowed; null for none. */
  static @Nullable Hand bookHand(PlayerRef player, boolean main, boolean off) {
    PlayerInventoryRef inventory = player.inventory();
    if (main && isChargeableBook(inventory.mainHand())) {
      return Hand.MAIN_HAND;
    }
    if (off && isChargeableBook(inventory.offHand())) {
      return Hand.OFF_HAND;
    }
    return null;
  }

  /**
   * Adds {@code gain} charge to the book in {@code hand}, raising one of its enchantments a level when it fills, as
   * Echo of Knowledge does. True when the book changed.
   */
  static boolean charge(PlayerRef player, Hand hand, int gain) {
    ItemRef held = player.inventory().hand(hand);
    if (gain <= 0 || !isChargeableBook(held)) {
      return false;
    }
    ItemRef book = held.copy();
    EnchantingEchoes.Charge charge = EnchantingEchoes.charge(book, gain, ECHO_THRESHOLD);
    if (!charge.changed()) {
      return false;
    }
    player.inventory().setHand(hand, book);
    if (charge.upgraded() != null) {
      EnchantingEchoes.announce(player, charge.upgraded());
    }
    return true;
  }

  /** A Quick-Click Enchant gesture: an enchanted book on the cursor clicked onto a single item in the inventory. */
  static boolean isBookClick(InventoryClickEvent e) {
    ItemRef current = e.currentItem();
    ItemRef cursor = e.cursor();
    return e.clickedKind() != null
        && e.action() == InventoryAction.SWAP_WITH_CURSOR
        && (e.click() == ClickKind.LEFT || e.click() == ClickKind.RIGHT)
        && (e.slotKind() == SlotKind.CONTAINER || e.slotKind() == SlotKind.ARMOR || e.slotKind() == SlotKind.QUICKBAR)
        && isChargeableBook(cursor) && cursor.amount() == 1
        && ItemKinds.isItem(current);
  }

  /** Enchantment levels kept in one text value, {@code id=level,id=level}. */
  static Map<Id, Integer> readLevels(@Nullable String raw) {
    Map<Id, Integer> levels = new LinkedHashMap<>();
    if (raw == null || raw.isBlank()) {
      return levels;
    }
    for (String part : raw.split(",")) {
      String[] pair = part.split("=", 2);
      if (pair.length == 2) {
        levels.put(Id.parse(pair[0]), Integer.parseInt(pair[1]));
      }
    }
    return levels;
  }

  /** The text value {@link #readLevels} reads back. */
  static String writeLevels(Map<Id, Integer> levels) {
    StringBuilder raw = new StringBuilder();
    levels.forEach((Id id, Integer level) -> {
      if (raw.length() > 0) {
        raw.append(',');
      }
      raw.append(id).append('=').append(level);
    });
    return raw.toString();
  }

  /**
   * Runs {@code commit} next tick when the grind went through: the grindstone emptied and is still the player's open
   * menu. Unlike Grindstone Recovery's own wait it ignores the grindstone cooldown other grind rewards set.
   */
  static void afterGrind(PlayerRef player, EnchantingGrindstones.Pull pull, Runnable commit) {
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.isOnline() && pull.inventory().equals(player.openMenuInventory())
          && EnchantingGrindstones.committedRemoval(pull.event(), pull.inventory())) {
        commit.run();
      }
    }, 1L);
  }

  /** How many items matching {@code match} the player carries. */
  static int count(PlayerRef player, Predicate<ItemRef> match) {
    int found = 0;
    PlayerInventoryRef inventory = player.inventory();
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef stack = inventory.item(slot);
      if (ItemKinds.isItem(stack) && match.test(stack)) {
        found += stack.amount();
      }
    }
    return found;
  }

  /** Takes {@code amount} items matching {@code match}; takes nothing and returns false when there are fewer. */
  static boolean take(PlayerRef player, Predicate<ItemRef> match, int amount) {
    if (amount <= 0 || count(player, match) < amount) {
      return false;
    }
    int need = amount;
    PlayerInventoryRef inventory = player.inventory();
    for (int slot = 0; slot < inventory.size() && need > 0; slot++) {
      ItemRef stack = inventory.item(slot);
      if (!ItemKinds.isItem(stack) || !match.test(stack)) {
        continue;
      }
      int used = Math.min(stack.amount(), need);
      ItemRef remainder = stack.copy();
      remainder.setAmount(stack.amount() - used);
      inventory.setItem(slot, remainder.amount() <= 0 ? null : remainder);
      need -= used;
    }
    return true;
  }

  /** New enchanting table offers, as Offer Reroll gives, with the table cooldown Offer Reroll respects. */
  static void reseed(PlayerRef player, int cooldownTicks) {
    player.setEnchantmentSeed(ThreadLocalRandom.current().nextInt());
    player.setCooldown(EnchantingRerolls.ENCHANTING_TABLE, Math.max(1, cooldownTicks));
  }
}

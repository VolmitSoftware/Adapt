package art.arcane.adapt.content.adaptation.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/** Extra enchantments rolled the way an enchanting table rolls them. */
public final class EnchantRolls {
  private static final int ROLLS_PER_EXTRA = 8;

  private EnchantRolls() {
  }

  /**
   * Up to {@code count} enchantments vanilla allows on {@code item} beside {@code existing}, none conflicting. Each comes
   * from a vanilla table roll at {@code power} on a plain stack of the same kind, so choice follows vanilla rarity and
   * levels follow vanilla's power table. A multi-level pick reads at least {@code minLevel}, never past its maximum.
   */
  public static Map<Id, Integer> compatibleExtra(ItemRef item, Map<Id, Integer> existing, int count, int power, int minLevel) {
    if (item == null || item.isEmpty() || count <= 0) {
      return Map.of();
    }
    ItemOps items = AdaptApi.platform().host().items();
    Id blankType = item.type().equals(EnchantingBooks.ENCHANTED_BOOK) ? EnchantingBooks.BOOK : item.type();
    List<Map<Id, Integer>> rolls = new ArrayList<>();
    for (int roll = 0; roll < count * ROLLS_PER_EXTRA; roll++) {
      ItemRef rolled = items.enchantWithLevels(items.create(blankType), Math.max(1, power), false, ThreadLocalRandom.current());
      rolls.add(EnchantingBooks.readEnchants(rolled));
    }
    return pick(item, existing, count, minLevel, rolls);
  }

  /** The first fits from {@code rolls}, in order, as {@link #compatibleExtra} keeps them. */
  static Map<Id, Integer> pick(ItemRef item, Map<Id, Integer> existing, int count, int minLevel, List<Map<Id, Integer>> rolls) {
    ItemOps items = AdaptApi.platform().host().items();
    boolean book = item.type().equals(EnchantingBooks.BOOK) || item.type().equals(EnchantingBooks.ENCHANTED_BOOK);
    Map<Id, Integer> picked = new LinkedHashMap<>();
    List<Id> present = new ArrayList<>(existing.keySet());
    for (Map<Id, Integer> roll : rolls) {
      for (Map.Entry<Id, Integer> entry : roll.entrySet()) {
        if (picked.size() >= count) {
          return picked;
        }
        Id enchant = entry.getKey();
        if (EnchantingCurseCleansing.isCurse(enchant) || (!book && !items.canEnchant(enchant, item))
            || EnchantingBooks.conflictsWithAny(present, enchant)) {
          continue;
        }
        int max = AdaptApi.platform().host().registries().enchantmentMaxLevel(enchant);
        if (max <= 0) {
          continue;
        }
        int level = Math.min(max, Math.max(entry.getValue(), max > 1 ? minLevel : 1));
        picked.put(enchant, Math.max(1, level));
        present.add(enchant);
      }
    }
    return picked;
  }
}

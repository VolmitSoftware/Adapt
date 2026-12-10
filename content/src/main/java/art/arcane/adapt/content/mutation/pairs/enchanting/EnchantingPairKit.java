package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingBooks;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingEchoes;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingGrindstones;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingRerolls;
import art.arcane.adapt.content.adaptation.hunter.HunterBigGameHunter;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowmeld;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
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

  /**
   * Draws what charged the book in {@code hand}: {@code spark} leaves {@code from} and flows into the book as
   * {@code stream}. {@code fallback} plays at the player's eyes where the cue does not.
   */
  static void feedBook(ContentComponent owner, Loc from, PlayerRef player, Hand hand, ParticleSpec spark,
                       ParticleSpec stream, @Nullable Rgb tint, Consumer<FxEmitter> fallback) {
    EnchantingCues.feed(owner, player.eyeLocation(), from, EnchantingCues.handPoint(player, hand), spark.type(),
        stream.type(), tint, FxPriority.AMBIENT, player, fallback);
  }

  /** The rune colour an enchantment shows in: red edges, blue wards, gold tools, orange fire, violet for the rest. */
  static Rgb runeColor(Id enchantment) {
    String path = enchantment.path();
    if (path.contains("sharpness") || path.contains("smite") || path.contains("bane") || path.contains("power")) {
      return Rgb.of(0xE0404A);
    }
    if (path.contains("protection") || path.equals("thorns") || path.equals("unbreaking")) {
      return Rgb.of(0x5C8DF0);
    }
    if (path.equals("efficiency") || path.equals("fortune") || path.equals("looting")) {
      return Rgb.of(0xF2C14E);
    }
    if (path.contains("fire") || path.equals("flame")) {
      return Rgb.of(0xFF8A2A);
    }
    return Rgb.of(0xB078FF);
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
   * Runs {@code commit} next tick when the grind went through ({@link EnchantingGrindstones#ground}) and the grindstone
   * is still the player's open menu. Unlike Grindstone Recovery's own wait it ignores the grindstone cooldown other grind rewards set.
   */
  static void afterGrind(PlayerRef player, EnchantingGrindstones.Pull pull, Runnable commit) {
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.isOnline() && pull.inventory().equals(player.openMenuInventory())
          && EnchantingGrindstones.ground(player, pull)) {
        commit.run();
      }
    }, 1L);
  }

  /**
   * Looting's extra drops: up to {@code looting} rolls, each landing at {@code chance}, add one item rolled from the
   * victim's own loot table, never a copy of what it already drops (chest contents, gear, picked-up items). Farmed
   * mobs and targets the killer may not hurt get none.
   */
  static void lootingDrops(PairAbility<?> owner, PlayerRef killer, LivingRef victim, int looting, double chance,
                           List<ItemRef> drops) {
    if (looting <= 0 || Mutations.farmed(killer, victim) || !owner.canDamageTarget(killer, victim)) {
      return;
    }
    for (int i = 0; i < looting; i++) {
      if (ThreadLocalRandom.current().nextDouble() >= chance) {
        continue;
      }
      List<ItemRef> rolled = HunterBigGameHunter.extraRoll(victim, killer).stream()
          .filter((ItemRef item) -> item != null && !item.isEmpty()).toList();
      if (rolled.isEmpty()) {
        return;
      }
      ItemRef extra = rolled.get(ThreadLocalRandom.current().nextInt(rolled.size())).copy();
      extra.setAmount(1);
      drops.add(extra);
    }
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
    if (!EnchantingCues.rerollOpenTable(player)) {
      player.setEnchantmentSeed(ThreadLocalRandom.current().nextInt());
    }
    player.setCooldown(EnchantingRerolls.ENCHANTING_TABLE, Math.max(1, cooldownTicks));
  }
}

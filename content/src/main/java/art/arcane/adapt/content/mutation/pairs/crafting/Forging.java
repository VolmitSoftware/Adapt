package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.item.ItemWear;
import art.arcane.adapt.api.item.MaxDurability;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.DoubleSupplier;
import art.arcane.adapt.content.skill.CraftingDeclarations;

/**
 * What the crafting abilities share: who crafted a piece, and a Masterwork roll for items Masterwork itself skips,
 * such as shields, bows, rods and arrows. Points are the bonus durability a piece carries, or for items without
 * durability a grade of 1 to 100.
 */
public final class Forging {
  private static final DataKey<UUID> CRAFTER = DataKey.adapt("crafted_by", DataCodecs.UUID_STRING);
  private static final DataKey<Integer> POINTS = DataKey.adapt("crafted_masterwork", DataCodecs.INT);
  private static final int GRADE_SCALE = 100;
  private static final double MINIMUM_SHARE = 0.5D;

  private Forging() {
  }

  /** Marks {@code item} as crafted by {@code crafter}, in place. */
  public static void stamp(ItemRef item, PlayerRef crafter) {
    item.data().set(CRAFTER, crafter.uuid());
  }

  /** Whether {@code item} carries {@code player}'s crafter mark. */
  public static boolean craftedBy(@Nullable ItemRef item, PlayerRef player) {
    return item != null && !item.isEmpty() && player.uuid().equals(item.data().get(CRAFTER));
  }

  /** Who crafted {@code item}, or null when it carries no mark. */
  public static @Nullable UUID crafter(@Nullable ItemRef item) {
    return item == null || item.isEmpty() ? null : item.data().get(CRAFTER);
  }

  /** The armor pieces the player wears that carry their own crafter mark, head to feet. */
  public static List<ItemRef> markedArmor(PlayerRef player) {
    return new ArrayList<>(markedSlots(player).values());
  }

  /**
   * Wears {@code amount} durability spread evenly over {@code pieces} (the worn pieces from {@link #markedArmor}), each
   * share drawn from the piece's Masterwork reserve first and the rest through the normal item damage path. False and
   * nothing worn when a piece is no longer worn or its share would break it.
   */
  public static boolean wear(PlayerRef player, List<ItemRef> pieces, int amount) {
    if (amount <= 0 || pieces.isEmpty()) {
      return amount <= 0;
    }
    Map<EquipmentSlot, ItemRef> worn = markedSlots(player);
    Map<EquipmentSlot, Integer> shares = new LinkedHashMap<>();
    int index = 0;
    for (ItemRef piece : pieces) {
      EquipmentSlot slot = slotOf(worn, piece, shares);
      if (slot == null) {
        return false;
      }
      int share = amount / pieces.size() + (index < amount % pieces.size() ? 1 : 0);
      ItemRef current = worn.get(slot);
      int damage = share - Math.min(share, CraftingMasterwork.reserve(current));
      if (current.maxDamage() > 0 && !current.isUnbreakable() && current.damage() + damage >= current.maxDamage()) {
        return false;
      }
      shares.put(slot, share);
      index++;
    }
    for (Map.Entry<EquipmentSlot, Integer> share : shares.entrySet()) {
      ItemRef current = player.inventory().armor(share.getKey());
      int fromReserve = Math.min(share.getValue(), CraftingMasterwork.reserve(current));
      if (fromReserve > 0 && CraftingMasterwork.spendReserve(current, fromReserve)) {
        player.inventory().setArmor(share.getKey(), current);
      } else {
        fromReserve = 0;
      }
      ItemWear.damage(player, share.getKey(), share.getValue() - fromReserve);
    }
    return true;
  }

  private static Map<EquipmentSlot, ItemRef> markedSlots(PlayerRef player) {
    Map<EquipmentSlot, ItemRef> marked = new LinkedHashMap<>();
    for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
      ItemRef piece = player.inventory().armor(slot);
      if (craftedBy(piece, player)) {
        marked.put(slot, piece);
      }
    }
    return marked;
  }

  private static @Nullable EquipmentSlot slotOf(Map<EquipmentSlot, ItemRef> worn, ItemRef piece,
                                                Map<EquipmentSlot, Integer> taken) {
    for (Map.Entry<EquipmentSlot, ItemRef> entry : worn.entrySet()) {
      if (!taken.containsKey(entry.getKey()) && entry.getValue().isSimilar(piece)) {
        return entry.getKey();
      }
    }
    return null;
  }

  /** The enabled Masterwork adaptation, or null. */
  public static @Nullable CraftingMasterwork masterwork() {
    CraftingMasterwork masterwork = PairAbility.owned(CraftingMasterwork.ID, CraftingMasterwork.class);
    return masterwork == null || !masterwork.isEnabled() ? null : masterwork;
  }

  /** The Masterwork points {@code item} carries, from Masterwork's own bonus or this kit's mark; 0 without either. */
  public static int points(@Nullable ItemRef item) {
    if (item == null || item.isEmpty()) {
      return 0;
    }
    CraftingMasterwork.Bonus bonus = CraftingMasterwork.bonus(item);
    if (bonus != null) {
      return Math.max(1, (int) Math.round(bonus.durabilityShare() * baseDurability(item)));
    }
    Integer points = item.data().get(POINTS);
    return points == null ? 0 : Math.max(0, points);
  }

  /** Whether {@code item} carries a Masterwork bonus of either kind. */
  public static boolean isMasterwork(@Nullable ItemRef item) {
    return points(item) > 0;
  }

  /** The player's Masterwork roll chance, 0 when Masterwork does not run for them. */
  public static double chance(PlayerRef player) {
    CraftingMasterwork masterwork = masterwork();
    int level = masterwork == null ? 0 : masterwork.getActiveLevel(player);
    if (level <= 0) {
      return 0D;
    }
    return clamp(masterwork.getRollChance(level) * Mutations.strength(masterwork, player));
  }

  /**
   * {@code item} with a Masterwork bonus rolled at the player's Masterwork chance times {@code chanceScale}; the same
   * item when the roll fails, Masterwork does not run, or the item already has a bonus.
   */
  public static ItemRef roll(PlayerRef player, ItemRef item, double chanceScale, DoubleSupplier random) {
    if (isMasterwork(item) || random.getAsDouble() >= clamp(chance(player) * chanceScale)) {
      return item;
    }
    return force(player, item, random.getAsDouble());
  }

  /**
   * {@code item} given a Masterwork bonus as if the roll succeeded, the bonus drawn at {@code randomUnit} in its range
   * (1 is the top); the same item when Masterwork does not run for the player or the item already has a bonus.
   */
  public static ItemRef force(PlayerRef player, ItemRef item, double randomUnit) {
    CraftingMasterwork masterwork = masterwork();
    int level = masterwork == null ? 0 : masterwork.getActiveLevel(player);
    if (level <= 0 || isMasterwork(item)) {
      return item;
    }
    double top = masterwork.getBonusPercent(level) * Mutations.strength(masterwork, player);
    double share = top * (MINIMUM_SHARE + ((1D - MINIMUM_SHARE) * clamp(randomUnit)));
    if ((CraftingMasterwork.isTool(item.type()) || Armor.is(item)) && baseDurability(item) > 0) {
      ItemRef applied = masterwork.apply(item, new CraftingMasterwork.Bonus(share, false));
      return applied == null ? item : applied;
    }
    int base = baseDurability(item);
    int points = Math.max(1, (int) Math.round(share * (base > 0 ? base : GRADE_SCALE)));
    return mark(item, points);
  }

  /** A copy of {@code item} carrying {@code points} of Masterwork by this kit's mark, with its lore line. */
  public static ItemRef mark(ItemRef item, int points) {
    ItemRef marked = item.copy();
    int base = baseDurability(marked);
    if (base > 0) {
      MaxDurability.set(marked, MaxDurability.of(marked) + points);
    }
    marked.data().set(POINTS, points);
    if (CraftingMasterwork.stamp(marked, new CraftingDeclarations.Masterwork(points, false, 0))) {
      return marked;
    }
    List<String> lore = new ArrayList<>(marked.lore());
    lore.add(TextFormat.AQUA + Text.key("adapt.crafting.masterwork.bonus")
        .withMarkup("bonus", TextFormat.GRAY + String.valueOf(points)).resolve());
    marked.setLore(lore);
    return marked;
  }

  /** The item type's own durability, 0 for items that do not wear. */
  public static int baseDurability(ItemRef item) {
    return Math.max(0, AdaptApi.platform().host().items().maxDurability(item.type()));
  }

  private static double clamp(double chance) {
    return Math.max(0D, Math.min(1D, chance));
  }
}

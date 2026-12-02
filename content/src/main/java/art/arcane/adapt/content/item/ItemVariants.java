package art.arcane.adapt.content.item;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.platform.EngineFeature;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Item model variants: an overlay drawn over an item's own model, set per stack on clients that carry Adapt's assets.
 * The asset generator builds one model per variant and base item from this list, so a variant only names bases it has.
 */
public final class ItemVariants {
  /** One overlay and the base items it has models for. */
  public record Variant(Id id, Set<Id> bases) {
    public Variant {
      bases = Set.copyOf(bases);
    }

    public boolean fits(Id type) {
      return bases.contains(type);
    }

    /** The item model of this variant over {@code base}. */
    public Id model(Id base) {
      return Id.adapt(id.path() + "/" + base.path());
    }
  }

  private static final List<String> TOOL_MATERIALS = List.of("wooden", "stone", "copper", "iron", "golden", "diamond", "netherite");
  private static final List<String> ARMOR_MATERIALS = List.of("leather", "chainmail", "copper", "iron", "golden", "diamond", "netherite");
  private static final List<String> WOODS = List.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove",
      "cherry", "pale_oak");
  private static final List<Variant> ALL = new ArrayList<>();
  private static final DataKey<Long> FLASH_UNTIL = DataKey.adapt("shield_flash_until", DataCodecs.LONG);

  public static final Set<Id> SWORDS = tools("sword");
  public static final Set<Id> SWORDS_AND_AXES = union(SWORDS, tools("axe"));
  public static final Set<Id> TOOLS = union(SWORDS_AND_AXES, union(tools("pickaxe"), union(tools("shovel"), tools("hoe"))));
  public static final Set<Id> ARMOR = armor();
  public static final Set<Id> BOOTS = pieces("boots");
  public static final Set<Id> SHIELD = Set.of(Id.minecraft("shield"));
  public static final Set<Id> HEADS = ids("zombie_head", "skeleton_skull", "creeper_head", "wither_skeleton_skull", "piglin_head");
  public static final Set<Id> RATIONS = ids("bread", "cooked_beef", "cooked_porkchop", "cooked_chicken", "cooked_mutton",
      "cooked_rabbit", "cooked_cod", "cooked_salmon", "baked_potato", "apple", "carrot", "potato", "beetroot",
      "melon_slice", "sweet_berries", "cookie", "pumpkin_pie", "dried_kelp");
  public static final Set<Id> WOOD = wood();

  public static final Variant CLOCKWORK_EDGE = variant("crafting/clockwork_edge", SWORDS_AND_AXES);
  public static final Variant FELT_LINING = variant("crafting/felt_lining", ARMOR);
  public static final Variant OSSUARY_REPAIR = variant("crafting/ossuary_repair", union(ARMOR, ids("turtle_helmet")));
  public static final Variant SOFT_SOLES = variant("crafting/soft_soles", BOOTS);
  public static final Variant BREWED_RATIONS = variant("crafting/brewed_rations", RATIONS);
  public static final Variant CHARTED_COMPASS = variant("crafting/charted_compass", ids("compass"));
  public static final Variant PATCH_PLANK = variant("crafting/patch_plank", SHIELD);
  public static final Variant PATCH_IRON = variant("crafting/patch_iron", SHIELD);
  public static final Variant SKULL_MASK = variant("crafting/skull_mask", HEADS);
  public static final Variant POTION_SPLICE = variant("crafting/potion_splice", ids("potion"));
  public static final Variant TIMBER_STAMP = variant("crafting/timber_stamp", WOOD);
  public static final List<Variant> MASTERWORK = List.of(variant("crafting/masterwork_1", union(TOOLS, ARMOR)),
      variant("crafting/masterwork_2", union(TOOLS, ARMOR)), variant("crafting/masterwork_3", union(TOOLS, ARMOR)));
  public static final List<Variant> HEIRLOOM = List.of(variant("swords/heirloom_1", SWORDS),
      variant("swords/heirloom_2", SWORDS), variant("swords/heirloom_3", SWORDS));
  public static final Variant BLAZE_HEIRLOOM = variant("swords/blaze_heirloom", SWORDS);
  public static final Variant AWAKENED = variant("swords/awakened", SWORDS);
  public static final Variant ARROW_RIPOSTE = variant("swords/arrow_riposte", SHIELD);
  public static final Variant GUARDBREAKER = variant("swords/guardbreaker", SHIELD);
  public static final List<Variant> BACKPACK = backpack();
  public static final Set<Id> POTIONS = ids("potion", "splash_potion", "lingering_potion");
  public static final List<Variant> AGED = List.of(variant("brewing/aged_1", POTIONS),
      variant("brewing/aged_2", POTIONS), variant("brewing/aged_3", POTIONS));
  public static final Variant FROSTED = variant("brewing/frosted", POTIONS);
  public static final Variant CLAY_STOPPER = variant("brewing/clay_stopper", POTIONS);
  public static final Variant SMOKED_GLASS = variant("brewing/smoked_glass", POTIONS);
  public static final Variant BLOOD_RED = variant("brewing/blood_red", POTIONS);
  public static final Variant SPORE_FLECKED = variant("brewing/spore_flecked", POTIONS);
  public static final Variant PETALS = variant("brewing/petals", POTIONS);
  public static final Variant MIXED_BANDS = variant("brewing/mixed_bands", POTIONS);
  public static final List<Variant> DOSES = List.of(variant("brewing/doses_1", POTIONS),
      variant("brewing/doses_2", POTIONS), variant("brewing/doses_3", POTIONS));
  public static final Variant MINERAL_SPARK = variant("brewing/mineral_spark", ids("redstone"));
  public static final List<Variant> RUNED_FILL = List.of(variant("enchanting/runed_1", ids("enchanted_book")),
      variant("enchanting/runed_2", ids("enchanted_book")), variant("enchanting/runed_3", ids("enchanted_book")));
  public static final Set<Id> TIME_BOTTLES = Set.of(Id.adapt("chrono_time_bottle"));
  public static final List<Variant> TIME_BOTTLE = List.of(variant("chronos/time_bottle_1", TIME_BOTTLES),
      variant("chronos/time_bottle_2", TIME_BOTTLES), variant("chronos/time_bottle_3", TIME_BOTTLES),
      variant("chronos/time_bottle_4", TIME_BOTTLES));
  public static final Variant DORMANT_CLOCK = variant("golemancy/dormant_clock", union(ids("snow_block", "iron_block",
      "bone_block", "copper_block", "exposed_copper", "weathered_copper", "oxidized_copper", "waxed_copper_block",
      "waxed_exposed_copper", "waxed_weathered_copper", "waxed_oxidized_copper"), Set.of(Id.adapt("dormant_golem_snow"),
      Id.adapt("dormant_golem_iron"), Id.adapt("dormant_golem_bone"), Id.adapt("dormant_golem_copper"))));
  public static final Variant BARROW_WHET = variant("excavation/barrow_whet", SWORDS);
  public static final List<Variant> MUD_COAT = List.of(variant("excavation/mud_coat_1", SWORDS),
      variant("excavation/mud_coat_2", SWORDS), variant("excavation/mud_coat_3", SWORDS));
  public static final List<Variant> SHIELD_CRACK = List.of(variant("discovery/shield_crack_1", SHIELD),
      variant("discovery/shield_crack_2", SHIELD), variant("discovery/shield_crack_3", SHIELD));

  private ItemVariants() {
  }

  /** Every variant, in declaration order. */
  public static List<Variant> all() {
    return List.copyOf(ALL);
  }

  /** Whether stacks here can carry a variant: Adapt's assets are on the clients and the platform sets item models. */
  public static boolean live() {
    return Declarations.registered() && AdaptApi.platform().host().supports(EngineFeature.ITEM_MODEL);
  }

  /** Draws {@code variant} over {@code item}; false, leaving the item alone, where it cannot. */
  public static boolean apply(@Nullable ItemRef item, Variant variant) {
    if (item == null || item.isEmpty() || !variant.fits(item.type()) || !live()) {
      return false;
    }
    item.setItemModel(variant.model(item.type()));
    return true;
  }

  /** Removes {@code variant} from {@code item} when it is the one drawn. */
  public static void clear(@Nullable ItemRef item, Variant variant) {
    if (item != null && !item.isEmpty() && variant.fits(item.type()) && variant.model(item.type()).equals(item.itemModel())) {
      item.setItemModel(null);
    }
  }

  /** Whether {@code item} currently draws {@code variant}. */
  public static boolean shows(@Nullable ItemRef item, Variant variant) {
    return item != null && !item.isEmpty() && variant.fits(item.type()) && variant.model(item.type()).equals(item.itemModel());
  }

  /**
   * Shows {@code variant} on the shield {@code holder} carries for {@code ticks}, then restores its own model. The
   * flashed stack is tagged, so the restore finds it wherever the holder moved it; a stack that escaped the restore is
   * settled by {@link #bareShield} the next time it could flash.
   */
  public static void flashShield(PlayerRef holder, Variant variant, int ticks) {
    if (!live()) {
      return;
    }
    for (Hand hand : List.of(Hand.OFF_HAND, Hand.MAIN_HAND)) {
      ItemRef shield = holder.inventory().hand(hand);
      if (shield != null && SHIELD.contains(shield.type()) && bareShield(shield) && apply(shield, variant)) {
        long until = System.currentTimeMillis() + Math.max(1, ticks) * 50L;
        shield.data().set(FLASH_UNTIL, until);
        holder.inventory().setHand(hand, shield);
        AdaptApi.scheduler().runEntity(holder, () -> endFlash(holder, until), Math.max(1, ticks));
        return;
      }
    }
  }

  /**
   * Whether {@code shield} draws its own model, after dropping a flash whose time has run out. Write the stack back
   * to its slot afterwards.
   */
  public static boolean bareShield(ItemRef shield) {
    Long until = shield.data().get(FLASH_UNTIL);
    if (until != null && until <= System.currentTimeMillis()) {
      shield.setItemModel(null);
      shield.data().remove(FLASH_UNTIL);
    }
    return shield.itemModel() == null;
  }

  private static void endFlash(PlayerRef holder, long until) {
    PlayerInventoryRef inventory = holder.inventory();
    if (unflash(inventory.offHand(), until)) {
      inventory.setOffHand(inventory.offHand());
      return;
    }
    if (unflash(inventory.cursor(), until)) {
      inventory.setCursor(inventory.cursor());
      return;
    }
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef item = inventory.item(slot);
      if (unflash(item, until)) {
        inventory.setItem(slot, item);
        return;
      }
    }
  }

  private static boolean unflash(@Nullable ItemRef item, long until) {
    if (item == null || item.isEmpty() || !SHIELD.contains(item.type())) {
      return false;
    }
    Long tagged = item.data().get(FLASH_UNTIL);
    if (tagged == null || tagged != until) {
      return false;
    }
    item.setItemModel(null);
    item.data().remove(FLASH_UNTIL);
    return true;
  }

  /** The backpack variant for its mode, fill step 0 to 3, and whether its flap is open. */
  public static Variant backpack(boolean bundle, int fill, boolean open) {
    int step = Math.max(0, Math.min(3, fill));
    return BACKPACK.get(((bundle ? 1 : 0) * 8) + (step * 2) + (open ? 1 : 0));
  }

  private static List<Variant> backpack() {
    List<Variant> variants = new ArrayList<>();
    for (String mode : List.of("slots", "bundle")) {
      for (int fill = 0; fill < 4; fill++) {
        variants.add(variant("crafting/backpack_" + mode + "_" + fill, Set.of(Id.adapt("backpack"))));
        variants.add(variant("crafting/backpack_" + mode + "_" + fill + "_open", Set.of(Id.adapt("backpack"))));
      }
    }
    return List.copyOf(variants);
  }

  private static Variant variant(String path, Set<Id> bases) {
    Variant variant = new Variant(Id.adapt(path), bases);
    ALL.add(variant);
    return variant;
  }

  private static Set<Id> tools(String kind) {
    Set<Id> ids = new LinkedHashSet<>();
    for (String material : TOOL_MATERIALS) {
      ids.add(Id.minecraft(material + "_" + kind));
    }
    return Set.copyOf(ids);
  }

  private static Set<Id> pieces(String piece) {
    Set<Id> ids = new LinkedHashSet<>();
    for (String material : ARMOR_MATERIALS) {
      ids.add(Id.minecraft(material + "_" + piece));
    }
    return Set.copyOf(ids);
  }

  private static Set<Id> armor() {
    return union(union(pieces("helmet"), pieces("chestplate")), union(pieces("leggings"), pieces("boots")));
  }

  private static Set<Id> wood() {
    Set<Id> ids = new LinkedHashSet<>();
    for (String wood : WOODS) {
      ids.add(Id.minecraft(wood + "_log"));
      ids.add(Id.minecraft(wood + "_planks"));
    }
    ids.add(Id.minecraft("stick"));
    return Set.copyOf(ids);
  }

  private static Set<Id> ids(String... paths) {
    Set<Id> ids = new LinkedHashSet<>();
    for (String path : paths) {
      ids.add(Id.minecraft(path));
    }
    return Set.copyOf(ids);
  }

  private static Set<Id> union(Set<Id> a, Set<Id> b) {
    Set<Id> ids = new LinkedHashSet<>(a);
    ids.addAll(b);
    return Set.copyOf(ids);
  }
}

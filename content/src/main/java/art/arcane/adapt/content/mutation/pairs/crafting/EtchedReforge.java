package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.crafting.upgraded.GrandArtisan;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareResultEvent;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Crafting leading Enchanting, first ability: a smithing table reforge with an enchanted book in the template slot
 * writes the book's enchantments onto the gear; at level 3 a Masterwork piece also raises its lowest enchantment.
 * The smithing table lets only recipe ingredients into its slots, so the ability registers a smithing recipe that takes
 * any enchanted book, reforgeable gear and its material; the result it would make is always replaced or cleared.
 */
public final class EtchedReforge extends PairAbility<EtchedReforge.Config> {
  private static final int TEMPLATE_SLOT = 0;
  private static final int GEAR_SLOT = 1;
  private static final int MATERIAL_SLOT = 2;
  private static final int RESULT_SLOT = 3;
  private static final Id BOOK = Id.minecraft("enchanted_book");
  /** The enchantment the level 3 raise lifted on a piece; present on a piece that was raised, which is raised once. */
  private static final DataKey<String> RAISED = DataKey.adapt("etched_raised", DataCodecs.STRING);
  static final Id RECIPE = Id.adapt("crafting-etched-reforge");
  private static final List<String> TIERS = List.of("wooden", "stone", "iron", "golden", "diamond", "netherite", "copper",
      "leather", "chainmail");
  private static final List<String> PIECES = List.of("sword", "pickaxe", "axe", "shovel", "hoe", "spear", "helmet",
      "chestplate", "leggings", "boots");
  private static final List<String> MATERIALS = List.of("oak_planks", "spruce_planks", "birch_planks", "jungle_planks",
      "acacia_planks", "dark_oak_planks", "mangrove_planks", "cherry_planks", "pale_oak_planks", "bamboo_planks",
      "crimson_planks", "warped_planks", "cobblestone", "cobbled_deepslate", "blackstone", "iron_ingot", "gold_ingot",
      "diamond", "netherite_ingot", "copper_ingot", "leather", "turtle_scute", "scute");
  private final Map<UUID, ItemRef> previews = playerState();

  public EtchedReforge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bookshelf"));
    ItemRef book = AdaptApi.platform().host().items().create(BOOK, 1);
    registerRecipe(RecipeSpec.smithing(RECIPE, new Ingredient.Matching(BOOK, book, (ItemRef item) -> !item.storedEnchantments().isEmpty()),
        new Ingredient.AnyOf(gear()), new Ingredient.AnyOf(materials()), book));
  }

  /** Every piece of gear a reforge material belongs to. */
  static Set<Id> gear() {
    Set<Id> gear = new LinkedHashSet<>();
    for (String tier : TIERS) {
      for (String piece : PIECES) {
        Id id = Id.minecraft(tier + "_" + piece);
        for (String material : MATERIALS) {
          if (GrandArtisan.reforgeMaterial(id, Id.minecraft(material))) {
            gear.add(id);
            break;
          }
        }
      }
    }
    gear.add(Id.minecraft("turtle_helmet"));
    gear.removeIf((Id id) -> !known(id));
    return gear;
  }

  /** Every material a reforge takes. */
  static Set<Id> materials() {
    Set<Id> materials = new LinkedHashSet<>();
    for (String material : MATERIALS) {
      Id id = Id.minecraft(material);
      if (known(id)) {
        materials.add(id);
      }
    }
    return materials;
  }

  /** Whether this Minecraft version has {@code item}. */
  static boolean known(Id item) {
    return AdaptApi.platform().host().registries().exists(RegistryKind.ITEM, item);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().enchantmentsByLevel, level)), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareResultEvent e) {
    PlayerRef player = e.player();
    previews.remove(player.uuid());
    if (e.kind() != InventoryKind.SMITHING || e.inputs().size() <= MATERIAL_SLOT) {
      return;
    }
    ItemRef book = e.inputs().get(TEMPLATE_SLOT);
    int level = getActiveLevel(player);
    ItemRef etched = level <= 0 || !readyToFire(player) ? null : etched(book, e.inputs().get(GEAR_SLOT), e.inputs().get(MATERIAL_SLOT), level);
    if (etched != null) {
      e.setResult(etched);
      previews.put(player.uuid(), etched);
    } else if (book != null && BOOK.equals(book.type())) {
      e.setResult(AdaptApi.platform().host().items().empty());
    }
  }

  /** The gear with the book written onto it, or null when the three inputs are not an etched reforge. */
  @Nullable ItemRef etched(ItemRef book, ItemRef gear, ItemRef material, int level) {
    Etching etching = etching(book, gear, material, level);
    return etching == null ? null : etching.item();
  }

  /** The reforge of the three inputs: the gear it makes and the enchantments written at the book's own levels. */
  private @Nullable Etching etching(ItemRef book, ItemRef gear, ItemRef material, int level) {
    if (book == null || !BOOK.equals(book.type()) || book.storedEnchantments().isEmpty() || gear == null || gear.isEmpty()
        || gear.amount() != 1 || material == null || material.isEmpty()
        || !GrandArtisan.reforgeMaterial(gear.type(), material.type())) {
      return null;
    }
    List<Map.Entry<Id, Integer>> offered = new ArrayList<>(book.storedEnchantments().entrySet());
    offered.sort(Map.Entry.<Id, Integer>comparingByValue().reversed());
    ItemRef etched = gear.copy();
    int limit = byLevel(getConfig().enchantmentsByLevel, level);
    List<Map.Entry<Id, Integer>> written = new ArrayList<>();
    for (Map.Entry<Id, Integer> enchantment : offered) {
      if (written.size() >= limit) {
        break;
      }
      if (!AdaptApi.platform().host().items().canEnchant(enchantment.getKey(), etched) || conflicts(etched, enchantment.getKey())) {
        continue;
      }
      etched.setEnchantment(enchantment.getKey(), Math.max(enchantment.getValue(), etched.enchantmentLevel(enchantment.getKey())));
      written.add(enchantment);
    }
    if (written.isEmpty()) {
      return null;
    }
    boolean raised = level >= 3 && Forging.isMasterwork(etched) && !etched.data().has(RAISED) && raiseLowest(etched);
    return new Etching(etched, written, raised);
  }

  /** The level {@code enchantment} had before an Etched Reforge raised it; {@code level} for a piece it never raised. */
  public static int unraised(ItemRef item, Id enchantment, int level) {
    String raised = item.data().get(RAISED);
    return raised != null && raised.equals(enchantment.toString()) ? Math.max(1, level - 1) : level;
  }

  private boolean raiseLowest(ItemRef gear) {
    Map<String, Integer> caps = new LinkedHashMap<>();
    for (String entry : getConfig().maxLevels) {
      String[] parts = entry.split(":");
      if (parts.length == 2) {
        caps.put(parts[0], Integer.parseInt(parts[1].trim()));
      }
    }
    Map.Entry<Id, Integer> lowest = null;
    for (Map.Entry<Id, Integer> enchantment : gear.enchantments().entrySet()) {
      int cap = caps.getOrDefault(enchantment.getKey().path(), 1);
      if (enchantment.getValue() < cap && (lowest == null || enchantment.getValue() < lowest.getValue())) {
        lowest = enchantment;
      }
    }
    if (lowest == null) {
      return false;
    }
    gear.setEnchantment(lowest.getKey(), lowest.getValue() + 1);
    gear.data().set(RAISED, lowest.getKey().toString());
    return true;
  }

  private static boolean conflicts(ItemRef gear, Id candidate) {
    for (Id existing : gear.enchantments().keySet()) {
      if (!existing.equals(candidate) && AdaptApi.platform().host().items().enchantmentsConflict(existing, candidate)) {
        return true;
      }
    }
    return false;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(InventoryClickEvent e) {
    PlayerRef player = e.player();
    ItemRef preview = previews.get(player.uuid());
    if (preview == null || e.viewKind() != InventoryKind.SMITHING || e.slotKind() != SlotKind.RESULT) {
      return;
    }
    e.setCancelled(true);
    fire(player, null, player.location(), false, preview);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef preview = context(ItemRef.class);
    InventoryRef top = player.openMenuInventory();
    Etching etching = preview == null || top == null ? null
        : etching(top.item(TEMPLATE_SLOT), top.item(GEAR_SLOT), top.item(MATERIAL_SLOT), use.level());
    if (etching == null) {
      return Outcome.MISSED;
    }
    ItemRef nothing = AdaptApi.platform().host().items().empty();
    ItemRef book = top.item(TEMPLATE_SLOT);
    ItemRef material = top.item(MATERIAL_SLOT);
    top.setItem(TEMPLATE_SLOT, book.amount() > 1 ? book.copyWithAmount(book.amount() - 1) : nothing);
    top.setItem(GEAR_SLOT, nothing);
    top.setItem(MATERIAL_SLOT, material.amount() > 1 ? material.copyWithAmount(material.amount() - 1) : nothing);
    top.setItem(RESULT_SLOT, nothing);
    previews.remove(player.uuid());
    ScribedLibrary.learn(player, etching.written());
    Refunds.give(player, etching.item().copy());
    Loc table = player.openMenuLocation();
    Loc at = table == null ? player.location() : table.add(0.5D, 0.5D, 0.5D);
    cue(at, new FxCue(CraftingPairCues.ETCHED_REFORGE, FxArgs.builder().integer("count", etching.written().size())
            .flag("raised", etching.raised()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.ENCHANT, 18, 0, 0.6D, 0, 0.4D, 0.3D)
            .sound(Sounds.BLOCK_ANVIL_USE, 0.5F, 1.4F));
    return Outcome.QUIET;
  }

  private record Etching(ItemRef item, List<Map.Entry<Id, Integer>> written, boolean raised) {
  }

  @ConfigDescription("A reforge at a smithing table with an enchanted book in the template slot writes the book's enchantments onto the gear.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Enchantments of the book written at levels 1, 2 and 3, highest level first.", impact = "Higher values carry over more of the book.")
    int[] enchantmentsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Highest level each enchantment can be raised to, as id:level without the minecraft prefix.", impact = "Raising a cap lets the level 3 bonus push that enchantment further.")
    List<String> maxLevels = new ArrayList<>(List.of("protection:4", "fire_protection:4", "blast_protection:4",
        "projectile_protection:4", "feather_falling:4", "respiration:3", "depth_strider:3", "thorns:3", "unbreaking:3",
        "sharpness:5", "smite:5", "bane_of_arthropods:5", "knockback:2", "fire_aspect:2", "looting:3", "sweeping_edge:3",
        "efficiency:5", "fortune:3", "power:5", "punch:2", "luck_of_the_sea:3", "lure:3", "loyalty:3", "impaling:5",
        "riptide:3", "quick_charge:3", "piercing:4", "soul_speed:3", "swift_sneak:3", "density:5", "breach:4", "wind_burst:3"));
  }
}

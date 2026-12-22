package art.arcane.adapt.content.mutation.signature;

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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.discovery.FirstVisits;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerLootGenerateEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.GeneratedStructure;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Discovery leading Enchanting, first ability: the first time you open a structure chest and its loot rolls, every
 * enchantment on the books of the roll rises to its vanilla maximum, from level 2 on its gear too, and from level 3 the
 * chest adds one book of the structure's signature enchantment at its maximum.
 */
public final class Lorekeeper extends PairAbility<Lorekeeper.Config> {
  private static final Id ENCHANTED_BOOK = Id.minecraft("enchanted_book");
  private static final Id IN_ENCHANTING_TABLE = Id.minecraft("in_enchanting_table");
  private static final Map<Id, Integer> VANILLA_MAX = vanillaMaxima();

  private final Set<String> opened = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Roll> rolling = new ConcurrentHashMap<>();

  public Lorekeeper(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lectern"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, level >= getConfig().gearLevel ? text("books_and_gear").resolve() : text("books").resolve(), 1);
    statLore(v, onOff(level >= getConfig().signatureLevel), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerLootGenerateEvent e) {
    PlayerRef player = e.player();
    Loc at = e.location();
    if (getActiveLevel(player) <= 0 || at.world() == null) {
      return;
    }
    BlockRef chest = at.world().blockAt(at);
    InventoryRef loot = chest.container();
    if (loot == null || !opened.add(player.uuid() + ":" + at.world().uid() + ":" + chest.x() + ":" + chest.y() + ":" + chest.z())) {
      return;
    }
    int[] half = half(loot.size(), chest.containerHalves().indexOf(chest), chest.containerHalves().size());
    Map<Integer, ItemRef> before = stacks(loot, half);
    AdaptApi.scheduler().runAt(at, () -> {
      BlockRef rolled = at.world().blockAt(at);
      if (!player.isOnline() || rolled.container() == null) {
        return;
      }
      rolling.put(player.uuid(), new Roll(before, half));
      try {
        fire(player, null, rolled.center(), Mutations.farmed(rolled));
      } finally {
        rolling.remove(player.uuid());
      }
    }, 1);
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = use.at();
    Roll roll = rolling.get(use.player().uuid());
    InventoryRef loot = at == null || roll == null ? null : at.world().blockAt(at).container();
    if (loot == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    boolean gear = level >= getConfig().gearLevel;
    int firstSlot = -1;
    for (Map.Entry<Integer, ItemRef> slot : stacks(loot, roll.half()).entrySet()) {
      ItemRef old = roll.before().get(slot.getKey());
      ItemRef item = slot.getValue();
      boolean book = ENCHANTED_BOOK.equals(item.type());
      if (old != null && sameEnchantments(old, item) || !book && !gear) {
        continue;
      }
      if (book ? raiseBook(item) : raiseGear(item)) {
        loot.setItem(slot.getKey(), item);
        firstSlot = firstSlot < 0 ? slot.getKey() : firstSlot;
      }
    }
    int added = level >= getConfig().signatureLevel ? addSignature(loot, roll.half(), at) : -1;
    int slot = firstSlot >= 0 ? firstSlot : added;
    if (slot < 0) {
      return Outcome.MISSED;
    }
    boolean signature = added >= 0;
    cue(at, new FxCue(DiscoveryDeclarations.CUE_LOREKEEPER, FxArgs.builder().integer("slot", slot).flag("added", signature).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter emitter) -> emitter.only(use.player())
            .burst(Particles.ENCHANT, 12, 0.5D)
            .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.6F, 1.3F));
    return Outcome.QUIET;
  }

  /** Raises every stored enchantment of the book to its maximum; whether any rose. */
  private static boolean raiseBook(ItemRef book) {
    boolean raised = false;
    for (Map.Entry<Id, Integer> enchantment : new HashMap<>(book.storedEnchantments()).entrySet()) {
      int max = maximum(enchantment.getKey());
      if (enchantment.getValue() < max) {
        book.setStoredEnchantment(enchantment.getKey(), max);
        raised = true;
      }
    }
    return raised;
  }

  /** Raises every enchantment of the gear to its maximum; whether any rose. */
  private static boolean raiseGear(ItemRef gear) {
    boolean raised = false;
    for (Map.Entry<Id, Integer> enchantment : new HashMap<>(gear.enchantments()).entrySet()) {
      int max = maximum(enchantment.getKey());
      if (enchantment.getValue() < max) {
        gear.setEnchantment(enchantment.getKey(), max);
        raised = true;
      }
    }
    return raised;
  }

  /** Puts the structure's signature book in the first free slot of the half that rolled; the slot, or -1 when it is full. */
  private int addSignature(InventoryRef loot, int[] half, Loc at) {
    Id enchantment = signature(at);
    if (enchantment == null) {
      return -1;
    }
    for (int slot = half[0]; slot < Math.min(half[1], loot.size()); slot++) {
      ItemRef current = loot.item(slot);
      if (current == null || current.isEmpty()) {
        ItemRef book = AdaptApi.platform().host().items().create(ENCHANTED_BOOK);
        book.setStoredEnchantment(enchantment, maximum(enchantment));
        loot.setItem(slot, book);
        return slot;
      }
    }
    return -1;
  }

  /** The enchantment of the structure around {@code at} from the config table, else a random table-pool one. */
  private Id signature(Loc at) {
    Map<String, String> table = new HashMap<>();
    for (String row : getConfig().signatureMap) {
      int split = row.indexOf('=');
      if (split > 0) {
        table.put(row.substring(0, split).trim(), row.substring(split + 1).trim());
      }
    }
    for (GeneratedStructure structure : FirstVisits.structuresAround(at)) {
      String mapped = table.get(structure.structure().toString());
      if (mapped != null) {
        return Id.parse(mapped);
      }
    }
    List<Id> pool = new ArrayList<>(AdaptApi.platform().host().registries().tagValues(RegistryKind.ENCHANTMENT, IN_ENCHANTING_TABLE));
    if (pool.isEmpty()) {
      for (String id : getConfig().tablePool) {
        pool.add(Id.parse(id));
      }
    }
    if (pool.isEmpty()) {
      return null;
    }
    pool.sort((Id a, Id b) -> a.toString().compareTo(b.toString()));
    return pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
  }

  /** The vanilla maximum for a vanilla enchantment, which modpacks may raise in the registry; the registry's otherwise. */
  static int maximum(Id enchantment) {
    int registry = AdaptApi.platform().host().registries().enchantmentMaxLevel(enchantment);
    Integer vanilla = VANILLA_MAX.get(enchantment);
    return vanilla == null ? registry : Math.min(registry, vanilla);
  }

  /** The slots {@code [from, to)} of the half that rolled: the whole container unless it is one of two halves. */
  static int[] half(int size, int index, int halves) {
    if (halves != 2 || index < 0) {
      return new int[]{0, size};
    }
    int split = size / 2;
    return index == 0 ? new int[]{0, split} : new int[]{split, size};
  }

  private static boolean sameEnchantments(ItemRef a, ItemRef b) {
    return a.type().equals(b.type()) && a.storedEnchantments().equals(b.storedEnchantments())
        && a.enchantments().equals(b.enchantments());
  }

  private static Map<Integer, ItemRef> stacks(InventoryRef loot, int[] half) {
    Map<Integer, ItemRef> stacks = new HashMap<>();
    for (int slot = half[0]; slot < Math.min(half[1], loot.size()); slot++) {
      ItemRef item = loot.item(slot);
      if (item != null && !item.isEmpty() && (ENCHANTED_BOOK.equals(item.type()) || !item.enchantments().isEmpty())) {
        stacks.put(slot, item.copy());
      }
    }
    return stacks;
  }

  private static Map<Id, Integer> vanillaMaxima() {
    Map<Id, Integer> max = new HashMap<>();
    for (String one : List.of("aqua_affinity", "binding_curse", "channeling", "flame", "infinity", "mending",
        "multishot", "silk_touch", "vanishing_curse")) {
      max.put(Id.minecraft(one), 1);
    }
    for (String two : List.of("fire_aspect", "frost_walker", "knockback", "punch")) {
      max.put(Id.minecraft(two), 2);
    }
    for (String three : List.of("depth_strider", "fortune", "looting", "loyalty", "luck_of_the_sea", "lure",
        "quick_charge", "respiration", "riptide", "soul_speed", "sweeping", "sweeping_edge", "swift_sneak", "thorns",
        "unbreaking", "wind_burst", "lunge")) {
      max.put(Id.minecraft(three), 3);
    }
    for (String four : List.of("blast_protection", "breach", "feather_falling", "fire_protection", "piercing",
        "projectile_protection", "protection")) {
      max.put(Id.minecraft(four), 4);
    }
    for (String five : List.of("bane_of_arthropods", "density", "efficiency", "impaling", "power", "sharpness",
        "smite")) {
      max.put(Id.minecraft(five), 5);
    }
    return Map.copyOf(max);
  }

  private record Roll(Map<Integer, ItemRef> before, int[] half) {
  }

  @ConfigDescription("Books in structure loot you open first roll at full strength, gear too at level 2, and each chest adds its structure's signature book at level 3.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Level from which enchanted gear in the roll is raised to maximum too.", impact = "Higher values keep gear untouched for longer.")
    int gearLevel = 2;
    @ConfigDoc(value = "Level from which each chest adds one book of its structure's signature enchantment.", impact = "Higher values delay the signature book.")
    int signatureLevel = 3;
    @ConfigDoc(value = "Structure and the enchantment its chests add, as structure=enchantment.", impact = "Each row changes the book that structure adds.")
    List<String> signatureMap = List.of("minecraft:ancient_city=minecraft:swift_sneak",
        "minecraft:bastion_remnant=minecraft:soul_speed", "minecraft:end_city=minecraft:mending",
        "minecraft:stronghold=minecraft:mending", "minecraft:mansion=minecraft:mending");
    @ConfigDoc(value = "Enchantments the random signature book draws from where the game gives no enchanting table tag.", impact = "Fewer entries make the random book more predictable.")
    List<String> tablePool = List.of("minecraft:protection", "minecraft:fire_protection", "minecraft:feather_falling",
        "minecraft:blast_protection", "minecraft:projectile_protection", "minecraft:respiration", "minecraft:aqua_affinity",
        "minecraft:thorns", "minecraft:depth_strider", "minecraft:sharpness", "minecraft:smite", "minecraft:bane_of_arthropods",
        "minecraft:knockback", "minecraft:fire_aspect", "minecraft:looting", "minecraft:sweeping_edge", "minecraft:efficiency",
        "minecraft:silk_touch", "minecraft:unbreaking", "minecraft:fortune", "minecraft:power", "minecraft:punch",
        "minecraft:flame", "minecraft:infinity", "minecraft:luck_of_the_sea", "minecraft:lure", "minecraft:loyalty",
        "minecraft:impaling", "minecraft:riptide", "minecraft:channeling", "minecraft:multishot", "minecraft:quick_charge",
        "minecraft:piercing", "minecraft:mending");
  }
}

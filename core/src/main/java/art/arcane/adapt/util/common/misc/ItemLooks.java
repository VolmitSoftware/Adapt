package art.arcane.adapt.util.common.misc;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.engine.item.look.ItemLook;
import art.arcane.adapt.engine.item.look.LookModel;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;

/**
 * Adapt's art for items that are plain vanilla materials. A look marks its stack with a custom model data number; the
 * client mod's resources and the resource pack, both generated from {@link #LOOKS} (see
 * {@link art.arcane.adapt.engine.item.look.ItemLookFiles}), draw that number on that material as the look's texture,
 * and a client with neither keeps drawing the material.
 * <p>Adding a look: one entry in a block below, {@code look("<key>", "<vanilla material>")} or
 * {@code look("<key>", "<material>", LookModel.HANDHELD)} for a tool held at an angle, plus one 16x16 PNG at
 * {@code adapters/client-common/src/main/resources/assets/adapt/textures/item/<key>.png}. Models and vanilla
 * overrides are generated; write none. A look's number is {@link #FIRST} plus its block's base plus its place in the
 * block, so entries are only ever appended to a block. Addons ship looks in their asset bundle instead
 * ({@code looks/<path>.json}); their numbers come from {@link #addonNumber}.
 */
public final class ItemLooks {
  public static final int FIRST = 4_902_900;
  /** Addon looks are numbered from here, by a hash of their id. */
  public static final int ADDON_FIRST = FIRST + 100_000;
  public static final int ADDON_SPAN = 1 << 20;

  /** A look before it is numbered. */
  private record Entry(String key, String material, LookModel model) {
  }

  public static final List<ItemLook> LOOKS = concat(
      block(0,
          look("tool-agility-grappling-line", "fishing_rod"),
          look("tool-architect-masons-template", "paper"),
          look("tool-brewing-bandolier", "leather"),
          look("tool-crafting-artisans-ledger", "written_book"),
          look("tool-crafting-prefab-crate", "chest"),
          look("tool-discovery-explorers-atlas", "book"),
          look("tool-excavation-grading-stakes", "stick"),
          look("tool-herbalism-scarecrow", "hay_block"),
          look("tool-hunter-trackers-compass", "compass"),
          look("tool-pickaxe-prospectors-charge", "firework_star"),
          look("tool-ranged-quiver", "rabbit_hide"),
          look("tool-ranged-ricochet-arrow", "arrow"),
          look("tool-ranged-snare-arrow", "arrow"),
          look("tool-rift-anchor", "lodestone"),
          look("tool-rift-eye", "ender_eye"),
          look("tool-seaborne-tide-shrine", "conduit"),
          look("tool-signature-enchanting-crafting-runed-book", "enchanted_book"),
          look("tool-stealth-smoke-pellet", "firework_star"),
          look("tool-swords-whetstone", "flint"),
          look("tool-taming-whistle", "goat_horn"),
          look("chalk-wand", "stick"),
          look("chalk-polyline", "stick"),
          look("chalk-compass", "stick"),
          look("chalk-arc-bow", "stick"),
          look("knowledge-orb", "snowball"),
          look("experience-orb", "snowball"),
          look("measuring-tape", "stick")),
      block(100,
          look("golemancy-crook", "iron_hoe", LookModel.HANDHELD),
          look("golemancy-core-blank", "firework_star"),
          look("golemancy-core-guardian", "firework_star"),
          look("golemancy-core-gatherer", "firework_star"),
          look("golemancy-core-harvester", "firework_star"),
          look("golemancy-core-lumber", "firework_star"),
          look("golemancy-core-breaker", "firework_star"),
          look("golemancy-core-rancher", "firework_star"),
          look("golemancy-core-sorter", "firework_star"),
          look("golemancy-core-angler", "firework_star"),
          look("golemancy-core-shattered", "firework_star"),
          look("golemancy-node-blank", "clay_ball"),
          look("golemancy-node-guard", "brick"),
          look("golemancy-node-collection", "brick"),
          look("golemancy-node-deposit", "brick"),
          look("golemancy-node-harvest", "brick"),
          look("golemancy-node-lumber", "brick"),
          look("golemancy-node-breaker", "brick"),
          look("golemancy-node-pasture", "brick"),
          look("golemancy-node-input", "brick"),
          look("golemancy-node-filter", "brick"),
          look("golemancy-node-fishing", "brick"),
          look("golemancy-rune-blank", "plenty_pottery_sherd"),
          look("golemancy-rune-swiftness-1", "explorer_pottery_sherd"),
          look("golemancy-rune-swiftness-2", "explorer_pottery_sherd"),
          look("golemancy-rune-swiftness-3", "explorer_pottery_sherd"),
          look("golemancy-rune-might-1", "arms_up_pottery_sherd"),
          look("golemancy-rune-might-2", "arms_up_pottery_sherd"),
          look("golemancy-rune-might-3", "arms_up_pottery_sherd"),
          look("golemancy-rune-ember-1", "burn_pottery_sherd"),
          look("golemancy-rune-ember-2", "burn_pottery_sherd"),
          look("golemancy-rune-ember-3", "burn_pottery_sherd"),
          look("golemancy-rune-tide-1", "angler_pottery_sherd"),
          look("golemancy-rune-tide-2", "angler_pottery_sherd"),
          look("golemancy-rune-tide-3", "angler_pottery_sherd"),
          look("golemancy-rune-order-1", "sheaf_pottery_sherd"),
          look("golemancy-rune-order-2", "sheaf_pottery_sherd"),
          look("golemancy-rune-order-3", "sheaf_pottery_sherd"),
          look("golemancy-rune-entropy-1", "danger_pottery_sherd"),
          look("golemancy-rune-entropy-2", "danger_pottery_sherd"),
          look("golemancy-rune-entropy-3", "danger_pottery_sherd"),
          look("golemancy-rune-bulwark-1", "shelter_pottery_sherd"),
          look("golemancy-rune-bulwark-2", "shelter_pottery_sherd"),
          look("golemancy-rune-bulwark-3", "shelter_pottery_sherd"),
          look("golemancy-dormant-iron", "iron_block"),
          look("golemancy-dormant-frost", "snow_block"),
          look("golemancy-dormant-bone", "bone_block"),
          look("golemancy-dormant-copper-0", "copper_block"),
          look("golemancy-dormant-copper-1", "exposed_copper"),
          look("golemancy-dormant-copper-2", "weathered_copper"),
          look("golemancy-dormant-copper-3", "oxidized_copper"),
          look("golemancy-dormant-copper-0-waxed", "waxed_copper_block"),
          look("golemancy-dormant-copper-1-waxed", "waxed_exposed_copper"),
          look("golemancy-dormant-copper-2-waxed", "waxed_weathered_copper"),
          look("golemancy-dormant-copper-3-waxed", "waxed_oxidized_copper"),
          look("golemancy-masterwork-heart", "heart_of_the_sea"),
          look("architect-elevator", "note_block"),
          look("backpack", "bundle"),
          look("snare_line", "tripwire_hook"),
          look("bound_snowball", "snowball"),
          look("bound_ender_pearl", "ender_pearl"),
          look("bound_eye_of_ender", "ender_eye"),
          look("chrono_time_bottle", "potion"),
          look("chrono_time_bomb", "lingering_potion"),
          look("bound_redstone_torch", "redstone_torch"),
          look("rift-conduit-taglock", "ender_pearl"),
          look("rift-ender-taglock", "ender_pearl"),
          look("tragoul-blood-globe", "magma_cream"),
          look("tragoul-bone-globe", "snowball"),
          look("chisel", "flint")),
      block(300,
          look("golemancy-home-chest", "chest"),
          look("golemancy-carried", "chest")));

  private static final Map<String, ItemLook> BY_KEY = byKey();

  private ItemLooks() {
  }

  /** The built-in look {@code key}, or null. */
  public static ItemLook look(String key) {
    return BY_KEY.get(key);
  }

  /** The custom model data number of the built-in look {@code key}, or 0 when it has no look. */
  public static int number(String key) {
    ItemLook look = BY_KEY.get(key);
    return look == null ? 0 : look.number();
  }

  /** The number of look {@code id}: a built-in one in {@code adapt}, else one an installed addon ships; 0 when none. */
  public static int number(Id id) {
    if (Id.ADAPT.equals(id.namespace())) {
      return number(id.path());
    }
    for (ItemLook look : addons()) {
      if (look.id().equals(id)) {
        return look.number();
      }
    }
    return 0;
  }

  /** The built-in looks and then every look the installed addons ship. */
  public static List<ItemLook> all() {
    List<ItemLook> addons = addons();
    if (addons.isEmpty()) {
      return LOOKS;
    }
    List<ItemLook> all = new ArrayList<>(LOOKS);
    all.addAll(addons);
    return List.copyOf(all);
  }

  /** The number an addon look {@code id} gets: the same on every server and client. */
  public static int addonNumber(Id id) {
    CRC32 crc = new CRC32();
    crc.update(id.toString().getBytes(StandardCharsets.UTF_8));
    return ADDON_FIRST + (int) (crc.getValue() % ADDON_SPAN);
  }

  /** Marks {@code item} with the built-in look {@code key}; an item without that look is left alone. */
  public static void apply(ItemRef item, String key) {
    stamp(item, number(key));
  }

  /** Marks {@code item} with look {@code id}, built in or an addon's; an unknown look leaves the item alone. */
  public static void apply(ItemRef item, Id id) {
    stamp(item, number(id));
  }

  /** Like {@link #apply(ItemRef, String)} unless the server's models file already gives {@code model} its own art. */
  public static void applyUnlessCustom(ItemRef item, String key, CustomModel model) {
    boolean custom = model.model() != 0 || model.modelKey() != null && !CustomModel.EMPTY_KEY.equals(model.modelKey());
    if (!custom) {
      apply(item, key);
    }
  }

  private static void stamp(ItemRef item, int number) {
    if (number != 0) {
      AdaptPorts.get(CustomModelPort.class, CustomModelPort.NONE).setCustomModelData(item, number);
    }
  }

  private static List<ItemLook> addons() {
    AdaptCore core = AdaptCore.current();
    return core == null ? List.of() : core.assets().itemLooks();
  }

  private static Entry look(String key, String material) {
    return look(key, material, LookModel.GENERATED);
  }

  private static Entry look(String key, String material, LookModel model) {
    return new Entry(key, material, model);
  }

  private static List<ItemLook> block(int base, Entry... entries) {
    List<ItemLook> looks = new ArrayList<>(entries.length);
    for (int index = 0; index < entries.length; index++) {
      Entry entry = entries[index];
      looks.add(new ItemLook(Id.adapt(entry.key()), Id.minecraft(entry.material()), entry.model(), FIRST + base + index));
    }
    return looks;
  }

  @SafeVarargs
  private static List<ItemLook> concat(List<ItemLook>... blocks) {
    List<ItemLook> all = new ArrayList<>();
    for (List<ItemLook> block : blocks) {
      all.addAll(block);
    }
    return List.copyOf(all);
  }

  private static Map<String, ItemLook> byKey() {
    Map<String, ItemLook> looks = new HashMap<>();
    for (ItemLook look : LOOKS) {
      if (looks.put(look.id().path(), look) != null) {
        throw new IllegalStateException("Two looks named " + look.id());
      }
    }
    return Map.copyOf(looks);
  }
}

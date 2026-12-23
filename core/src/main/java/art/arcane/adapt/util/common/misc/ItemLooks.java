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
 * <p>Adding a look: one entry below, {@code look(<unused number>, "<key>", "<vanilla material>")} or
 * {@code look(<number>, "<key>", "<material>", LookModel.HANDHELD)} for a tool held at an angle, one 16x16 PNG at
 * {@code adapters/client-common/src/main/resources/assets/adapt/textures/item/<key>.png}, and its row appended to the
 * ledger {@code core/src/test/resources/art/arcane/adapt/util/common/misc/item-looks.tsv}. Models and vanilla
 * overrides are generated; write none. An entry never changes: to move a look to another material or model, move its
 * entry to {@link #RETIRED} and add a new one with a new number. Addons ship looks in their asset bundle instead
 * ({@code looks/<path>.json}); their numbers come from {@link #addonNumber}.
 */
public final class ItemLooks {
  /** Addon looks are numbered from here, by a hash of their id. */
  public static final int ADDON_FIRST = 5_002_900;
  public static final int ADDON_SPAN = 1 << 20;

  public static final List<ItemLook> LOOKS = List.of(
      look(4_902_900, "tool-agility-grappling-line", "fishing_rod"),
      look(4_902_901, "tool-architect-masons-template", "paper"),
      look(4_902_902, "tool-brewing-bandolier", "leather"),
      look(4_902_903, "tool-crafting-artisans-ledger", "written_book"),
      look(4_902_904, "tool-crafting-prefab-crate", "chest"),
      look(4_902_905, "tool-discovery-explorers-atlas", "book"),
      look(4_902_906, "tool-excavation-grading-stakes", "stick"),
      look(4_902_907, "tool-herbalism-scarecrow", "hay_block"),
      look(4_902_908, "tool-hunter-trackers-compass", "compass"),
      look(4_902_909, "tool-pickaxe-prospectors-charge", "firework_star"),
      look(4_902_910, "tool-ranged-quiver", "rabbit_hide"),
      look(4_902_911, "tool-ranged-ricochet-arrow", "arrow"),
      look(4_902_912, "tool-ranged-snare-arrow", "arrow"),
      look(4_902_913, "tool-rift-anchor", "lodestone"),
      look(4_902_914, "tool-rift-eye", "ender_eye"),
      look(4_902_915, "tool-seaborne-tide-shrine", "conduit"),
      look(4_902_916, "tool-signature-enchanting-crafting-runed-book", "enchanted_book"),
      look(4_902_917, "tool-stealth-smoke-pellet", "firework_star"),
      look(4_902_918, "tool-swords-whetstone", "flint"),
      look(4_902_919, "tool-taming-whistle", "goat_horn"),
      look(4_902_920, "chalk-wand", "stick"),
      look(4_902_921, "chalk-polyline", "stick"),
      look(4_902_922, "chalk-compass", "stick"),
      look(4_902_923, "chalk-arc-bow", "stick"),
      look(4_902_924, "knowledge-orb", "snowball"),
      look(4_902_925, "experience-orb", "snowball"),
      look(4_902_926, "measuring-tape", "stick"),
      look(4_903_000, "golemancy-crook", "iron_hoe", LookModel.HANDHELD),
      look(4_903_001, "golemancy-core-blank", "firework_star"),
      look(4_903_002, "golemancy-core-guardian", "firework_star"),
      look(4_903_003, "golemancy-core-gatherer", "firework_star"),
      look(4_903_004, "golemancy-core-harvester", "firework_star"),
      look(4_903_005, "golemancy-core-lumber", "firework_star"),
      look(4_903_006, "golemancy-core-breaker", "firework_star"),
      look(4_903_007, "golemancy-core-rancher", "firework_star"),
      look(4_903_008, "golemancy-core-sorter", "firework_star"),
      look(4_903_009, "golemancy-core-angler", "firework_star"),
      look(4_903_010, "golemancy-core-shattered", "firework_star"),
      look(4_903_011, "golemancy-node-blank", "clay_ball"),
      look(4_903_012, "golemancy-node-guard", "brick"),
      look(4_903_013, "golemancy-node-collection", "brick"),
      look(4_903_014, "golemancy-node-deposit", "brick"),
      look(4_903_015, "golemancy-node-harvest", "brick"),
      look(4_903_016, "golemancy-node-lumber", "brick"),
      look(4_903_017, "golemancy-node-breaker", "brick"),
      look(4_903_018, "golemancy-node-pasture", "brick"),
      look(4_903_019, "golemancy-node-input", "brick"),
      look(4_903_020, "golemancy-node-filter", "brick"),
      look(4_903_021, "golemancy-node-fishing", "brick"),
      look(4_903_022, "golemancy-rune-blank", "plenty_pottery_sherd"),
      look(4_903_023, "golemancy-rune-swiftness-1", "explorer_pottery_sherd"),
      look(4_903_024, "golemancy-rune-swiftness-2", "explorer_pottery_sherd"),
      look(4_903_025, "golemancy-rune-swiftness-3", "explorer_pottery_sherd"),
      look(4_903_026, "golemancy-rune-might-1", "arms_up_pottery_sherd"),
      look(4_903_027, "golemancy-rune-might-2", "arms_up_pottery_sherd"),
      look(4_903_028, "golemancy-rune-might-3", "arms_up_pottery_sherd"),
      look(4_903_029, "golemancy-rune-ember-1", "burn_pottery_sherd"),
      look(4_903_030, "golemancy-rune-ember-2", "burn_pottery_sherd"),
      look(4_903_031, "golemancy-rune-ember-3", "burn_pottery_sherd"),
      look(4_903_032, "golemancy-rune-tide-1", "angler_pottery_sherd"),
      look(4_903_033, "golemancy-rune-tide-2", "angler_pottery_sherd"),
      look(4_903_034, "golemancy-rune-tide-3", "angler_pottery_sherd"),
      look(4_903_035, "golemancy-rune-order-1", "sheaf_pottery_sherd"),
      look(4_903_036, "golemancy-rune-order-2", "sheaf_pottery_sherd"),
      look(4_903_037, "golemancy-rune-order-3", "sheaf_pottery_sherd"),
      look(4_903_038, "golemancy-rune-entropy-1", "danger_pottery_sherd"),
      look(4_903_039, "golemancy-rune-entropy-2", "danger_pottery_sherd"),
      look(4_903_040, "golemancy-rune-entropy-3", "danger_pottery_sherd"),
      look(4_903_041, "golemancy-rune-bulwark-1", "shelter_pottery_sherd"),
      look(4_903_042, "golemancy-rune-bulwark-2", "shelter_pottery_sherd"),
      look(4_903_043, "golemancy-rune-bulwark-3", "shelter_pottery_sherd"),
      look(4_903_044, "golemancy-dormant-iron", "iron_block"),
      look(4_903_045, "golemancy-dormant-frost", "snow_block"),
      look(4_903_046, "golemancy-dormant-bone", "bone_block"),
      look(4_903_047, "golemancy-dormant-copper-0", "copper_block"),
      look(4_903_048, "golemancy-dormant-copper-1", "exposed_copper"),
      look(4_903_049, "golemancy-dormant-copper-2", "weathered_copper"),
      look(4_903_050, "golemancy-dormant-copper-3", "oxidized_copper"),
      look(4_903_051, "golemancy-dormant-copper-0-waxed", "waxed_copper_block"),
      look(4_903_052, "golemancy-dormant-copper-1-waxed", "waxed_exposed_copper"),
      look(4_903_053, "golemancy-dormant-copper-2-waxed", "waxed_weathered_copper"),
      look(4_903_054, "golemancy-dormant-copper-3-waxed", "waxed_oxidized_copper"),
      look(4_903_055, "golemancy-masterwork-heart", "heart_of_the_sea"),
      look(4_903_056, "architect-elevator", "note_block"),
      look(4_903_057, "backpack", "bundle"),
      look(4_903_058, "snare_line", "tripwire_hook"),
      look(4_903_059, "bound_snowball", "snowball"),
      look(4_903_060, "bound_ender_pearl", "ender_pearl"),
      look(4_903_061, "bound_eye_of_ender", "ender_eye"),
      look(4_903_062, "chrono_time_bottle", "potion"),
      look(4_903_063, "chrono_time_bomb", "lingering_potion"),
      look(4_903_064, "bound_redstone_torch", "redstone_torch"),
      look(4_903_065, "rift-conduit-taglock", "ender_pearl"),
      look(4_903_066, "rift-ender-taglock", "ender_pearl"),
      look(4_903_067, "tragoul-blood-globe", "magma_cream"),
      look(4_903_068, "tragoul-bone-globe", "snowball"),
      look(4_903_069, "chisel", "flint"),
      look(4_903_200, "golemancy-home-chest", "chest"),
      look(4_903_201, "golemancy-carried", "chest"),
      look(4_903_202, "golemancy-ui-golem-iron", "iron_block"),
      look(4_903_203, "golemancy-ui-golem-copper", "copper_block"),
      look(4_903_204, "golemancy-ui-golem-frost", "snow_block"),
      look(4_903_205, "golemancy-ui-golem-bone", "bone_block"),
      look(4_903_206, "golemancy-ui-mode-work", "iron_pickaxe"),
      look(4_903_207, "golemancy-ui-mode-follow", "lead"),
      look(4_903_208, "golemancy-ui-mode-stay", "armor_stand"),
      look(4_903_209, "golemancy-ui-mode-home", "oak_door"),
      look(4_903_210, "golemancy-ui-home", "compass"),
      look(4_903_211, "golemancy-ui-combat-on", "iron_sword"),
      look(4_903_212, "golemancy-ui-combat-off", "barrier"),
      look(4_903_213, "golemancy-ui-combat-locked", "shield"),
      look(4_903_214, "golemancy-ui-colossus-on", "iron_block"),
      look(4_903_215, "golemancy-ui-colossus-off", "iron_ingot"),
      look(4_903_216, "golemancy-ui-snow-trail-on", "snow_block"),
      look(4_903_217, "golemancy-ui-snow-trail-off", "snowball"),
      look(4_903_218, "golemancy-ui-channel-white", "white_dye"),
      look(4_903_219, "golemancy-ui-channel-orange", "orange_dye"),
      look(4_903_220, "golemancy-ui-channel-magenta", "magenta_dye"),
      look(4_903_221, "golemancy-ui-channel-light_blue", "light_blue_dye"),
      look(4_903_222, "golemancy-ui-channel-yellow", "yellow_dye"),
      look(4_903_223, "golemancy-ui-channel-lime", "lime_dye"),
      look(4_903_224, "golemancy-ui-channel-pink", "pink_dye"),
      look(4_903_225, "golemancy-ui-channel-gray", "gray_dye"),
      look(4_903_226, "golemancy-ui-channel-light_gray", "light_gray_dye"),
      look(4_903_227, "golemancy-ui-channel-cyan", "cyan_dye"),
      look(4_903_228, "golemancy-ui-channel-purple", "purple_dye"),
      look(4_903_229, "golemancy-ui-channel-blue", "blue_dye"),
      look(4_903_230, "golemancy-ui-channel-brown", "brown_dye"),
      look(4_903_231, "golemancy-ui-channel-green", "green_dye"),
      look(4_903_232, "golemancy-ui-channel-red", "red_dye"),
      look(4_903_233, "golemancy-ui-channel-black", "black_dye"),
      look(4_903_234, "golemancy-ui-channel-none", "glass_bottle"),
      look(4_903_235, "golemancy-ui-channels-clear", "glass_bottle"),
      look(4_903_236, "golemancy-ui-essence", "experience_bottle"),
      look(4_903_237, "golemancy-ui-release", "shears"),
      look(4_903_238, "golemancy-ui-guide", "knowledge_book"),
      look(4_903_239, "golemancy-ui-back", "arrow"),
      look(4_903_240, "golemancy-ui-previous", "arrow"),
      look(4_903_241, "golemancy-ui-next", "arrow"),
      look(4_903_242, "golemancy-ui-carried-more", "paper"),
      look(4_903_243, "golemancy-ui-equipment", "iron_chestplate"),
      look(4_903_244, "golemancy-ui-roster-empty", "paper"),
      look(4_903_245, "golemancy-ui-fetch-empty", "paper"),
      look(4_903_246, "golemancy-ui-confirm-message", "paper"),
      look(4_903_247, "golemancy-ui-bone-lattice", "bone_block"),
      look(4_903_248, "golemancy-ui-confirm-yes", "lime_stained_glass_pane"),
      look(4_903_249, "golemancy-ui-confirm-no", "red_stained_glass_pane"),
      look(4_903_250, "golemancy-ui-node-copy", "writable_book"),
      look(4_903_251, "golemancy-ui-node-paste", "book"),
      look(4_903_252, "golemancy-ui-priority", "gold_nugget"),
      look(4_903_253, "golemancy-ui-redstone-ignore", "redstone"),
      look(4_903_254, "golemancy-ui-redstone-powered", "redstone_torch"),
      look(4_903_255, "golemancy-ui-redstone-unpowered", "lever"),
      look(4_903_256, "golemancy-ui-whitelist", "white_wool"),
      look(4_903_257, "golemancy-ui-blacklist", "black_wool"),
      look(4_903_258, "golemancy-ui-tag-add", "name_tag"),
      look(4_903_259, "golemancy-ui-filter-tag", "name_tag"),
      look(4_903_260, "golemancy-ui-area-x", "red_concrete"),
      look(4_903_261, "golemancy-ui-area-y", "lime_concrete"),
      look(4_903_262, "golemancy-ui-area-z", "blue_concrete"),
      look(4_903_263, "golemancy-ui-area-select-stop", "barrier"),
      look(4_903_264, "golemancy-ui-fetch-amount-selected", "gold_nugget"),
      look(4_903_265, "golemancy-ui-fetch-amount-available", "gold_nugget"),
      look(4_903_266, "golemancy-ui-breaker-filter-ready", "iron_pickaxe"),
      look(4_903_267, "golemancy-ui-breaker-filter-needed", "barrier"),
      look(4_903_268, "golemancy-ui-breaker-silk", "string"),
      look(4_903_269, "golemancy-ui-breaker-silk-off", "string"),
      look(4_903_270, "golemancy-ui-breaker-fortune", "diamond"),
      look(4_903_271, "golemancy-ui-breaker-fortune-off", "diamond"),
      look(4_903_272, "golemancy-ui-sorter-overflow", "hopper"),
      look(4_903_273, "golemancy-ui-sorter-overflow-off", "hopper"),
      look(4_903_274, "golemancy-ui-sorter-restock", "chest"),
      look(4_903_275, "golemancy-ui-sorter-restock-off", "chest"),
      look(4_903_276, "golemancy-ui-sorter-match", "comparator"),
      look(4_903_277, "golemancy-ui-sorter-radius", "spyglass"),
      look(4_903_278, "golemancy-ui-sorter-fetch", "bundle"),
      look(4_903_279, "golemancy-ui-sorter-fetch-hopper", "hopper"),
      look(4_903_280, "golemancy-ui-rancher-species-all", "lead"),
      look(4_903_281, "golemancy-ui-rancher-keep", "hay_block"),
      look(4_903_282, "golemancy-ui-rancher-breed", "wheat"),
      look(4_903_283, "golemancy-ui-rancher-breed-off", "wheat"),
      look(4_903_284, "golemancy-ui-rancher-shear", "shears"),
      look(4_903_285, "golemancy-ui-rancher-shear-off", "shears"),
      look(4_903_286, "golemancy-ui-rancher-milk", "milk_bucket"),
      look(4_903_287, "golemancy-ui-rancher-milk-off", "milk_bucket"),
      look(4_903_288, "golemancy-ui-rancher-cull", "iron_sword"),
      look(4_903_289, "golemancy-ui-rancher-cull-off", "iron_sword"),
      look(4_903_290, "golemancy-ui-angler-water-ready", "water_bucket"),
      look(4_903_291, "golemancy-ui-angler-water-needed", "barrier"),
      look(4_903_292, "golemancy-ui-angler-junk", "rotten_flesh"),
      look(4_903_293, "golemancy-ui-angler-junk-off", "rotten_flesh"),
      look(4_903_294, "golemancy-rune-swiftness-4", "explorer_pottery_sherd"),
      look(4_903_295, "golemancy-rune-might-4", "arms_up_pottery_sherd"),
      look(4_903_296, "golemancy-rune-ember-4", "burn_pottery_sherd"),
      look(4_903_297, "golemancy-rune-tide-4", "angler_pottery_sherd"),
      look(4_903_298, "golemancy-rune-order-4", "sheaf_pottery_sherd"),
      look(4_903_299, "golemancy-rune-entropy-4", "danger_pottery_sherd"),
      look(4_903_300, "golemancy-rune-bulwark-4", "shelter_pottery_sherd"));

  /**
   * Looks no stack is marked with any more, by number. A pack keeps drawing each one on its material so that stacks
   * marked before it was retired keep their art.
   */
  public static final List<ItemLook> RETIRED = List.of();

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

  /** Every built-in look a pack or the client mod draws: the live ones, then the retired ones. */
  public static List<ItemLook> drawn() {
    if (RETIRED.isEmpty()) {
      return LOOKS;
    }
    List<ItemLook> drawn = new ArrayList<>(LOOKS);
    drawn.addAll(RETIRED);
    return List.copyOf(drawn);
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

  private static ItemLook look(int number, String key, String material) {
    return look(number, key, material, LookModel.GENERATED);
  }

  private static ItemLook look(int number, String key, String material, LookModel model) {
    return new ItemLook(Id.adapt(key), Id.minecraft(material), model, number);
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

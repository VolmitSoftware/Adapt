package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * What a weapon, tool or armor piece is made of, for Scrap Temper and Stripped for Parts. The material is read from the
 * item's own name; items with no material in the name are told apart by kind. Each material belongs to one of five
 * tiers that the two abilities' config tables are indexed by.
 */
enum ScrapMaterial {
  LEATHER("leather_", 0, "brown_wool"),
  WOOD("wooden_", 0, "oak_planks"),
  GOLD("golden_", 0, "gold_block"),
  STONE("stone_", 1, "cobblestone"),
  CHAIN("chainmail_", 1, "iron_bars"),
  IRON("iron_", 2, "iron_block"),
  COPPER("copper_", 2, "copper_block"),
  TURTLE("turtle_", 2, "green_concrete"),
  DIAMOND("diamond_", 3, "diamond_block"),
  NETHERITE("netherite_", 4, "netherite_block");

  /** Tiers in the config tables: leather, wood and gold; stone and chain; iron and copper; diamond; netherite. */
  static final int TIERS = 5;

  private final String prefix;
  private final int tier;
  private final Id block;

  ScrapMaterial(String prefix, int tier, String block) {
    this.prefix = prefix;
    this.tier = tier;
    this.block = Id.minecraft(block);
  }

  int tier() {
    return tier;
  }

  /** A block that crumbles into this material's colours. */
  Id block() {
    return block;
  }

  /** The material of a weapon, tool or armor piece; null for anything else. */
  static @Nullable ScrapMaterial of(@Nullable ItemRef item) {
    if (item == null || item.isEmpty() || !gear(item)) {
      return null;
    }
    String path = item.type().path();
    switch (path) {
      case "bow", "shield" -> {
        return WOOD;
      }
      case "crossbow" -> {
        return IRON;
      }
      case "trident", "mace" -> {
        return DIAMOND;
      }
      default -> {
      }
    }
    for (ScrapMaterial material : values()) {
      if (path.startsWith(material.prefix)) {
        return material;
      }
    }
    return null;
  }

  private static boolean gear(ItemRef item) {
    return ItemKinds.isTool(item) || ItemKinds.isRanged(item) || ItemKinds.isShield(item) || Armor.is(item);
  }
}

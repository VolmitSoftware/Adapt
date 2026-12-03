package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Locale;
import java.util.random.RandomGenerator;

/** Ingredients that crafting refunds hand back only rarely. An entry starting with {@code *} matches an id suffix. */
public final class RareIngredients {
  public static final String DOC = "Ingredients refunded only rarely. Use item ids; a leading * matches any id ending with the rest.";
  public static final String IMPACT = "Add items that should almost never come back from a refund.";
  public static final List<String> DEFAULTS = List.of("*_smithing_template", "nether_star", "netherite_ingot",
      "netherite_scrap", "ancient_debris", "heart_of_the_sea", "heavy_core", "echo_shard", "totem_of_undying", "elytra",
      "dragon_egg", "dragon_head", "wither_skeleton_skull", "enchanted_golden_apple", "shulker_shell", "trident");

  private RareIngredients() {
  }

  public static boolean rare(Id material, List<String> entries) {
    if (material == null || entries == null) {
      return false;
    }
    String full = material.toString();
    for (String entry : entries) {
      if (entry == null || entry.isBlank()) {
        continue;
      }
      String clean = entry.trim().toLowerCase(Locale.ROOT);
      if (clean.startsWith("*") ? full.endsWith(clean.substring(1)) : material.equals(Id.tryParse(clean))) {
        return true;
      }
    }
    return false;
  }

  /**
   * One ingredient to refund out of {@code materials}: a rare pick survives only {@code rareChance} of the time,
   * otherwise a common ingredient is refunded in its place, or nothing when the recipe has none.
   */
  public static Id pick(List<Id> materials, List<String> entries, double rareChance, RandomGenerator random) {
    if (materials.isEmpty()) {
      return null;
    }
    Id pick = materials.get(random.nextInt(materials.size()));
    if (!rare(pick, entries) || random.nextDouble() < rareChance) {
      return pick;
    }
    List<Id> common = materials.stream().filter((Id material) -> !rare(material, entries)).toList();
    return common.isEmpty() ? null : common.get(random.nextInt(common.size()));
  }
}

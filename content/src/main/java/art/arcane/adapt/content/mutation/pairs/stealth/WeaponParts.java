package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** What a mob's weapon is made of, as its crafting recipe uses it, for taking it apart or copying its pattern. */
final class WeaponParts {
  private static final Id STICK = Id.minecraft("stick");
  private static final Map<String, Id> MATERIALS = Map.of(
      "wooden", Id.minecraft("oak_planks"),
      "stone", Id.minecraft("cobblestone"),
      "iron", Id.minecraft("iron_ingot"),
      "golden", Id.minecraft("gold_ingot"),
      "diamond", Id.minecraft("diamond"),
      "netherite", Id.minecraft("diamond"));

  private WeaponParts() {
  }

  /** Whether {@code type} is a crossbow, axe or sword this table knows. */
  static boolean weapon(Id type) {
    return !parts(type).isEmpty();
  }

  /** The recipe parts of {@code type} and their counts, in recipe order; empty for anything else. */
  static Map<Id, Integer> parts(Id type) {
    Map<Id, Integer> parts = new LinkedHashMap<>();
    if (type == null || !type.isMinecraft()) {
      return parts;
    }
    String path = type.path();
    if (path.equals("crossbow")) {
      parts.put(STICK, 3);
      parts.put(Id.minecraft("string"), 2);
      parts.put(Id.minecraft("iron_ingot"), 1);
      parts.put(Id.minecraft("tripwire_hook"), 1);
      return parts;
    }
    int split = path.lastIndexOf('_');
    Id material = split <= 0 ? null : MATERIALS.get(path.substring(0, split));
    String tool = split <= 0 ? "" : path.substring(split + 1);
    if (material == null || !(tool.equals("sword") || tool.equals("axe"))) {
      return parts;
    }
    parts.put(material, tool.equals("sword") ? 2 : 3);
    parts.put(STICK, tool.equals("sword") ? 1 : 2);
    if (path.startsWith("netherite")) {
      parts.put(Id.minecraft("netherite_scrap"), 1);
    }
    return parts;
  }

  /** {@code share} of the parts of {@code type} as stacks, each count rounded to the nearest whole item. */
  static List<ItemRef> share(Id type, double share) {
    List<ItemRef> stacks = new ArrayList<>();
    for (Map.Entry<Id, Integer> part : parts(type).entrySet()) {
      int count = (int) Math.round(part.getValue() * share);
      if (count > 0) {
        stacks.add(AdaptApi.platform().host().items().create(part.getKey()).copyWithAmount(count));
      }
    }
    return stacks;
  }
}

package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/** Ores grouped into families, a stone ore and its deepslate twin as one, and the items that stand for each. */
public final class OreFamilies {
  private static final Map<String, String> ITEMS = Map.ofEntries(
      Map.entry("coal", "coal_ore"), Map.entry("raw_iron", "iron_ore"), Map.entry("iron_ingot", "iron_ore"),
      Map.entry("raw_copper", "copper_ore"), Map.entry("copper_ingot", "copper_ore"), Map.entry("raw_gold", "gold_ore"),
      Map.entry("gold_ingot", "gold_ore"), Map.entry("gold_nugget", "nether_gold_ore"), Map.entry("redstone", "redstone_ore"),
      Map.entry("lapis_lazuli", "lapis_ore"), Map.entry("diamond", "diamond_ore"), Map.entry("emerald", "emerald_ore"),
      Map.entry("quartz", "nether_quartz_ore"), Map.entry("netherite_scrap", "ancient_debris"),
      Map.entry("ancient_debris", "ancient_debris"));

  private OreFamilies() {
  }

  /** The family of an ore block, such as {@code iron_ore} for deepslate iron ore; null for anything else. */
  public static @Nullable String ofBlock(BlockStateRef state) {
    if (!ItemKinds.isOre(state) && !Id.minecraft("ancient_debris").equals(state.type())) {
      return null;
    }
    return state.type().path().replace("deepslate_", "");
  }

  /** The family an item stands for: an ore block's own, or the ore a raw drop, ingot or gem comes from. */
  public static @Nullable String ofItem(Id item) {
    String path = item.path();
    if (path.endsWith("_ore") || path.equals("ancient_debris")) {
      return path.replace("deepslate_", "");
    }
    return ITEMS.get(path);
  }

  /** Whether {@code block} belongs to {@code family}. */
  public static boolean member(Id block, String family) {
    return block.path().replace("deepslate_", "").equals(family);
  }
}

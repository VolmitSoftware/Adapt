package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Set;

/** The natural rock Agility's pickaxe abilities work on: stone families and ores that no player placed. */
final class PickRock {
  private static final Set<String> ROCK = Set.of("stone", "cobblestone", "mossy_cobblestone", "deepslate",
      "cobbled_deepslate", "tuff", "calcite", "granite", "diorite", "andesite", "netherrack", "basalt", "smooth_basalt",
      "blackstone", "end_stone", "dripstone_block", "obsidian", "ancient_debris");
  private static final String OBSIDIAN = "obsidian";
  private static final Set<String> OBSIDIAN_TIERS = Set.of("diamond_pickaxe", "netherite_pickaxe");

  private PickRock() {
  }

  /** Whether {@code block} is natural rock or ore: stone family or {@code *_ore}, never placed, never farmed. */
  static boolean natural(BlockRef block) {
    Id type = block.type();
    if (!type.isMinecraft() || !(ROCK.contains(type.path()) || type.path().endsWith("_ore"))) {
      return false;
    }
    return !XpProvenance.isPlayerPlaced(block) && !Mutations.farmed(block);
  }

  /**
   * Whether a bore through {@code block} with {@code pick} is allowed: natural, solid, not harder than
   * {@code maxHardness}, and obsidian only for diamond or netherite.
   */
  static boolean boreable(BlockRef block, ItemRef pick, double maxHardness) {
    if (block.isAir() || block.isLiquid() || block.hardness() < 0F || !natural(block) || !block.isPreferredTool(pick)) {
      return false;
    }
    if (OBSIDIAN.equals(block.type().path())) {
      return ItemKinds.isPickaxe(pick) && OBSIDIAN_TIERS.contains(pick.type().path());
    }
    return block.hardness() <= maxHardness;
  }
}

package art.arcane.adapt.platform.item;

import org.jetbrains.annotations.ApiStatus;

/**
 * Armor and armor toughness that an item stack's own attribute modifiers add while it is worn in one slot, counting
 * flat additions only. A value that is not finite or below zero is read as zero.
 *
 * @param armor armor points
 * @param toughness armor toughness points
 */
@ApiStatus.Experimental
public record ArmorStats(double armor, double toughness) {
  /** No armor and no toughness. */
  public static final ArmorStats NONE = new ArmorStats(0D, 0D);

  public ArmorStats {
    armor = Double.isFinite(armor) ? Math.max(0D, armor) : 0D;
    toughness = Double.isFinite(toughness) ? Math.max(0D, toughness) : 0D;
  }

  /** True when the stack adds armor or toughness in that slot. */
  public boolean grantsArmor() {
    return armor > 0D || toughness > 0D;
  }
}

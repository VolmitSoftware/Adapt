package art.arcane.adapt.api.item;

import org.jetbrains.annotations.ApiStatus;

/**
 * Which rule of {@link Armor} decided that an item is, or is not, armor. The constants are in the order the rules are
 * asked; the first that answers wins.
 */
@ApiStatus.Experimental
public enum ArmorMatch {
  /** The operator's excluded-armor list names the item; no later rule is asked. */
  EXCLUDED,
  /** The operator's extra-armor list names the item or one of its tags. */
  OPERATOR,
  /**
   * The item is in a vanilla or mod loader armor tag of one slot, such as {@code minecraft:head_armor} or
   * {@code forge:armors/helmets}, or in a slotless armor tag such as {@code c:armors} while it is worn in an armor slot.
   */
  TAG,
  /** The item is worn in an armor slot by its own equipment rule and adds armor or toughness there. */
  EQUIPPABLE,
  /** The item adds armor or toughness in an armor slot through its attribute modifiers. */
  ATTRIBUTE,
  /** The item is one of the vanilla helmets, chestplates, leggings or boots. */
  VANILLA,
  /** No rule matched. */
  NONE;

  /** True when the item counts as armor. */
  public boolean matches() {
    return this != EXCLUDED && this != NONE;
  }
}

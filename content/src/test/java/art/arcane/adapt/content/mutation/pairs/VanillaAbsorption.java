package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.platform.entity.LivingRef;

/** Absorption as the game keeps it: clamped to the max absorption attribute, whose base is 0. */
public final class VanillaAbsorption {
  private VanillaAbsorption() {
  }

  /** Sets the max absorption base to the game's 0, so only effects and modifiers raise the ceiling. */
  public static void zeroCeiling(LivingRef living) {
    living.setAttributeBase(Attributes.MAX_ABSORPTION, 0D);
  }

  /** The absorption the game would keep under the current ceiling. */
  public static double kept(LivingRef living) {
    return Math.min(living.absorption(), living.attributeValue(Attributes.MAX_ABSORPTION));
  }
}
